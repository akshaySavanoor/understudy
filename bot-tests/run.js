// Understudy end-to-end bot tests.
//   node run.js [path/to/understudy.jar] [test-name-filter]
// Boots a fresh flat world, builds a test cave and a base with commands, connects two bots (Alex = the victim,
// Sam = the friend) and cues every scare. Each test checks what the bots actually received.
'use strict';
const fs = require('fs');
const path = require('path');
const { Server, Bot, Vec3, sleep } = require('./lib');

const JAR = process.argv[2] && process.argv[2].endsWith('.jar') ? process.argv[2]
    : path.join(__dirname, '..', 'build', 'libs', fs.readdirSync(path.join(__dirname, '..', 'build', 'libs'))
        .find(f => /^understudy-.*\.jar$/.test(f) && !f.includes('sources')));
const FILTER = (process.argv.slice(2).find(a => !a.endsWith('.jar')) || '').split(',').filter(Boolean);

// ---------------------------------------------------------------- the test world
// Flat world: bedrock at y=-64, players stand at y=-60 on the surface.
// Cave block (all natural stone) at x 380..420, z -20..20, y -63..-25:
const CAVE = {
    room: { x1: 392, x2: 408, z1: -6, z2: 6, floor: -49, top: -44 },     // lit room; stand at y=-49
    pit: { x1: 392, x2: 408, z1: -6, z2: 6, y1: -62, y2: -52 },          // cave under the room's 2-block floor
    tunnel: { x1: 409, x2: 419, z: 0, y: -49 },                          // 1 wide, 2 high, east of the room
    hall: { x1: 383, x2: 389, z1: -18, z2: 18, y: -49 },                 // dark hall, west of the room
};
const BASE = { bedFoot: new Vec3(5, -60, 25), bedHead: new Vec3(5, -60, 26), door: new Vec3(0, -60, 30),
    chest: new Vec3(3, -60, 24), stealChest: new Vec3(5, -60, 40), build: new Vec3(-4, -60, 18) };

async function buildWorld(s) {
    await s.cmd('gamerule commandModificationBlockLimit 1000000');
    await s.cmd('gamerule doDaylightCycle false');
    await s.cmd('gamerule doWeatherCycle false');
    await s.cmd('gamerule doMobSpawning false');
    await s.cmd('gamerule doInsomnia false');
    await s.cmd('gamerule keepInventory true');
    await s.cmd('time set 1000');
    await s.cmd('forceload add 368 -32 432 32', 1500);
    await s.cmd('forceload add -16 0 16 48', 1500);
    console.log(await s.cmd('fill 380 -63 -20 420 -25 20 minecraft:stone', 3000));
    const r = CAVE.room, p = CAVE.pit, t = CAVE.tunnel, h = CAVE.hall;
    await s.cmd(`fill ${p.x1} ${p.y1} ${p.z1} ${p.x2} ${p.y2} ${p.z2} minecraft:air`, 800);
    await s.cmd(`fill ${r.x1} ${r.floor} ${r.z1} ${r.x2} ${r.top} ${r.z2} minecraft:air`, 800);
    await s.cmd(`fill ${t.x1} ${t.y} ${t.z} ${t.x2} ${t.y + 1} ${t.z} minecraft:air`, 500);
    await s.cmd(`fill ${h.x1} ${h.y} ${h.z1} ${h.x2} ${h.y + 2} ${h.z2} minecraft:air`, 800);
    for (const [x, z] of [[393, -5], [407, -5], [393, 5], [407, 5], [400, -5], [400, 5], [396, 0], [404, 0]]) {
        await s.cmd(`setblock ${x} ${r.floor} ${z} minecraft:torch`, 100);
    }
    // The base: a bed, a door, chests.
    await s.cmd(`setblock ${BASE.bedFoot.x} -60 ${BASE.bedFoot.z} minecraft:red_bed[facing=south,part=foot]`);
    await s.cmd(`setblock ${BASE.bedHead.x} -60 ${BASE.bedHead.z} minecraft:red_bed[facing=south,part=head]`);
    await s.cmd(`setblock ${BASE.door.x} -60 ${BASE.door.z} minecraft:oak_door[half=lower,facing=south]`);
    await s.cmd(`setblock ${BASE.door.x} -59 ${BASE.door.z} minecraft:oak_door[half=upper,facing=south]`);
    await s.cmd(`setblock ${BASE.chest.x} -60 ${BASE.chest.z} minecraft:chest`);
    await s.cmd(`setblock ${BASE.stealChest.x} -60 ${BASE.stealChest.z} minecraft:chest`, 500);
}

// ---------------------------------------------------------------- helpers
const results = [];
let S, A, B;   // server, Alex, Sam

async function tp(bot, x, y, z, yaw = 0, pitch = 0) {
    await S.cmd(`tp ${bot.name} ${x} ${y} ${z} ${yaw} ${pitch}`, 900);
}

async function cue(command, ms = 600) {
    const out = await S.cmd('understudy ' + command, ms);
    return out.trim();
}

/** Walks the bot along a straight line with real movement (falls back to small teleports if it gets stuck). */
async function walk(bot, to, maxMs = 15000) {
    const b = bot.bot;
    const end = Date.now() + maxMs;
    let last = b.entity.position.clone(), stuck = 0;
    while (Date.now() < end) {
        const pos = b.entity.position;
        const flat = new Vec3(to.x, pos.y, to.z);
        if (pos.distanceTo(flat) < 0.6) break;
        await b.lookAt(flat.offset(0, 1.6, 0), true);
        b.setControlState('forward', true);
        await sleep(200);
        if (b.entity.position.distanceTo(last) < 0.05) {
            if (++stuck > 5) {
                const dir = flat.minus(pos);
                const step = dir.scaled(Math.min(1, 0.8 / Math.max(0.01, dir.norm())));
                await S.cmd(`tp ${bot.name} ${pos.x + step.x} ${pos.y} ${pos.z + step.z}`, 150);
            }
        } else stuck = 0;
        last = b.entity.position.clone();
    }
    b.setControlState('forward', false);
    await sleep(300);
}

function counts(list) {
    const c = {};
    for (const x of list) c[x] = (c[x] || 0) + 1;
    return c;
}

function moddedSpawns(bot, t) {
    // Understudy bodies are a modded entity type, unknown to vanilla data: any spawn whose type isn't vanilla.
    const { mcData } = require('./lib');
    return bot.since(t, 'spawn_entity').filter(p => !mcData.entities[p.data.type]
        || mcData.entities[p.data.type].name === 'player').map(p => ({ id: p.data.entityId,
        pos: new Vec3(p.data.x, p.data.y, p.data.z), type: (mcData.entities[p.data.type] || { name: 'modded#' + p.data.type }).name }));
}

function removed(bot, t, id) {
    return bot.since(t, 'entity_destroy').some(p => (p.data.entityIds || []).includes(id));
}

async function execIf(test) {
    const out = await S.cmd('execute if ' + test, 300);
    return /Test passed/.test(out);
}

/**
 * Registers a test. fn returns a string describing what happened, and throws (via check) on failure.
 * Every test also checks that Sam - who is not the target - received nothing private.
 */
const TESTS = [];
function test(name, fn, opts = {}) { TESTS.push({ name, fn, opts }); }

function check(cond, msg) { if (!cond) throw new Error(msg); }

function privateCheck(t, area) {
    // Sam must not receive the scare: no new modded bodies, no block changes in the area, no sounds there.
    const bodies = moddedSpawns(B, t);
    check(bodies.length === 0, `PRIVACY: Sam saw ${bodies.length} body/bodies`);
    if (area) {
        const blocks = B.blocksSince(t).filter(b => b.pos.distanceTo(area) < 24);
        check(blocks.length === 0, `PRIVACY: Sam got block changes ${JSON.stringify(blocks.slice(0, 3))}`);
    }
}

// ---------------------------------------------------------------- tests

test('learning', async () => {
    await tp(A, BASE.build.x, -60, BASE.build.z);
    await tp(B, -40, -60, -40);
    await S.cmd('give Alex minecraft:oak_planks 64');
    await S.cmd('give Sam minecraft:bricks 64', 800);
    for (const [bot, item] of [[A, 'oak_planks'], [B, 'bricks']]) {
        await bot.bot.equip(bot.bot.inventory.items().find(i => i.name === item), 'hand');
        const base = bot.bot.entity.position.floored();
        for (let i = 2; i < 9; i++) {
            const ref = bot.bot.blockAt(base.offset(i % 3 - 1, -1, 2 + Math.floor(i / 3)));
            if (!ref) continue;
            try { await bot.bot.placeBlock(ref, new Vec3(0, 1, 0)); } catch (e) { /* out of reach: fine */ }
            await sleep(250);
        }
    }
    const lines = {
        Alex: ['bro where r u', 'ok im going mining now', 'lol this cave is so dark', 'wait come here', 'guys come here quick',
            'i found iron', 'who took my pickaxe', 'brb', 'this is sus', 'ok wait', 'im low on food', 'nice house bro'],
        Sam: ['yo im at the base', 'anyone got iron?', 'brb food', 'come here man', 'lets gooo', 'i need wood',
            'where is everyone', 'ok', 'lol', 'gg', 'im building the farm', 'dont touch my chest'],
    };
    for (let i = 0; i < lines.Alex.length; i++) { await A.say(lines.Alex[i]); await B.say(lines.Sam[i]); }
    // Walk around so it learns spots and routes.
    await walk(A, new Vec3(BASE.build.x + 10, 0, BASE.build.z + 8));
    await walk(A, new Vec3(BASE.build.x - 6, 0, BASE.build.z - 4));
    const t = A.mark();
    A.bot.chat('/understudy status');
    await sleep(1200);
    const status = A.chatSince(t).join(' | ');
    check(/line|chat|message/i.test(status), 'status looks empty: ' + status);
    return status.slice(0, 400);
});

test('scene:evidence (break it, it stays gone)', async () => {
    await tp(A, 0, -60, -60);
    await tp(B, -200, -60, -200);
    const t = A.mark();
    const out = await cue('cue scene Alex Alex evidence', 1500);
    check(!/no |isn't|must|can't/i.test(out) || /Cued|only/i.test(out), 'cue failed: ' + out);
    const fake = A.blocksSince(t).find(b => b.name !== 'air');
    check(fake, 'Alex never got a fake block. Console: ' + out);
    const real = await execIf(`block ${fake.pos.x} ${fake.pos.y} ${fake.pos.z} minecraft:air`);
    check(real, 'the server world changed: the evidence block is real');
    await tp(A, fake.pos.x + 2.5, fake.pos.y, fake.pos.z + 0.5);
    await sleep(500);
    check(A.blockAt(fake.pos) === fake.name, 'fake block not in Alex\'s world before digging');
    const block = A.bot.blockAt(fake.pos);
    try { await A.bot.dig(block, true); } catch (e) { /* the block can vanish mid-dig: that's the point */ }
    await sleep(1500);
    const after = A.blockAt(fake.pos);
    check(after === 'air', `after breaking it Alex still sees ${after} (the old bug)`);
    privateCheck(t, fake.pos);
    return `${fake.name} at ${fake.pos} -> broken -> ${after}`;
});

test('scene:whisper', async () => {
    const t = A.mark();
    const out = await cue('cue scene Alex Alex whisper', 2500);
    const chat = A.chatSince(t);
    check(chat.length > 0 || /Cued/.test(out), 'no whisper. Console: ' + out);
    check(B.chatSince(t).length === 0, 'PRIVACY: Sam got chat ' + B.chatSince(t));
    return `console: ${out} | Alex chat: ${chat.join(' / ')}`;
});

test('scene:watch', async () => {
    const t = A.mark();
    const out = await cue('cue scene Alex Alex watch', 3000);
    const bodies = moddedSpawns(A, t);
    check(bodies.length > 0, 'no watcher appeared. Console: ' + out);
    privateCheck(t);
    await cue('cue end', 1000);
    return `body ${bodies[0].type} at ${bodies[0].pos.floored()} (${bodies[0].pos.distanceTo(A.bot.entity.position).toFixed(0)} blocks away)`;
});

test('haunt:mirror', async () => {
    await tp(A, BASE.build.x + 25, -60, BASE.build.z);
    const t = A.mark();
    const out = await cue('cue haunt Alex mirror', 3000);
    const bodies = moddedSpawns(A, t);
    check(bodies.length > 0, 'no mirror body. Console: ' + out);
    privateCheck(t);
    await cue('cue end', 1000);
    return `body at ${bodies[0].pos.floored()}`;
});

test('haunt:notes', async () => {
    const out = await cue('cue haunt Alex notes', 1500);
    const book = A.bot.inventory.items().find(i => i.name === 'written_book');
    check(book, 'no book in inventory. Console: ' + out);
    return `book: ${JSON.stringify(book.components || book.nbt || '').slice(0, 300)}`;
});

test('haunt:steps', async () => {
    await tp(A, 0, -60, -60, 0);
    const t = A.mark();
    const out = await cue('cue haunt Alex steps', 5000);
    const s = A.soundsSince(t);
    check(s.length >= 3, 'fewer than 3 step sounds: ' + s + ' Console: ' + out);
    privateCheck(t);
    return JSON.stringify(counts(s));
});

for (const scare of ['hiss', 'touch', 'fumble']) {
    test('haunt:' + scare, async () => {
        const t = A.mark();
        const out = await cue('cue haunt Alex ' + scare, 3000);
        check(/Cued/.test(out), 'cue failed: ' + out);
        const got = counts(A.since(t).map(p => p.name));
        privateCheck(t);
        return `${out} | sounds ${JSON.stringify(counts(A.soundsSince(t)))} | packets ${JSON.stringify(got)}`;
    });
}

test('haunt:knock (at the base, at night)', async () => {
    await S.cmd('time set 14000');
    await tp(A, BASE.door.x + 0.5, -60, BASE.door.z - 3, 0);
    const t = A.mark();
    const out = await cue('cue haunt Alex knock', 6000);
    check(/Cued/.test(out), 'cue failed: ' + out);
    const s = A.soundsSince(t);
    check(s.length >= 3, 'fewer than 3 knocks: ' + s);
    const door = A.blocksSince(t).filter(b => b.name.includes('door'));
    privateCheck(t, BASE.door);
    return `sounds ${JSON.stringify(counts(s))}, door updates: ${door.length}`;
});

test('haunt:chest', async () => {
    await tp(A, BASE.chest.x + 0.5, -60, BASE.chest.z + 3);
    const t = A.mark();
    const out = await cue('cue haunt Alex chest', 5000);
    check(/Cued/.test(out), 'cue failed: ' + out);
    const actions = A.since(t, 'block_action');
    check(actions.length >= 1, 'no chest lid animation');
    check(B.since(t, 'block_action').length === 0, 'PRIVACY: Sam saw the chest move');
    return `${actions.length} lid packets, sounds ${JSON.stringify(counts(A.soundsSince(t)))}`;
});

test('bed:occupied (you are lying in your own bed)', async () => {
    await S.cmd('time set 18000');
    await tp(A, BASE.bedFoot.x + 0.5, -60, BASE.bedFoot.z - 1.5);
    await cue('cue bed Alex occupied');
    const t = A.mark();
    const bed = A.bot.blockAt(BASE.bedHead);
    let err = '';
    try { await A.bot.sleep(bed); } catch (e) { err = e.message; }
    await sleep(2500);
    const chat = A.chatSince(t);
    const bodies = moddedSpawns(A, t);
    check(!A.bot.isSleeping, 'Alex fell asleep: the bed was not occupied');
    check(bodies.length > 0, 'no body in the bed. chat: ' + chat + ' err: ' + err);
    privateCheck(t);
    return `refused (${err || chat.join(' / ')}), body at ${bodies[0].pos.floored()}`;
});

test('bed:wake (wakes you, it stands at the foot of the bed)', async () => {
    await S.cmd('time set 18000');
    await cue('cue end', 300);
    await tp(A, BASE.bedFoot.x + 0.5, -60, BASE.bedFoot.z - 1.5);
    await sleep(3000);   // let the occupied body vanish
    await cue('cue bed Alex wake');
    const t = A.mark();
    let err = '';
    try { await A.bot.sleep(A.bot.blockAt(BASE.bedHead)); } catch (e) { err = e.message; }
    const slept = await A.waitUntil(() => A.bot.isSleeping, 3000);
    const woke = await A.waitUntil(() => slept && !A.bot.isSleeping, 20000);
    await sleep(1000);
    const bodies = moddedSpawns(A, t);
    check(slept, 'never fell asleep: ' + err + ' ' + A.chatSince(t));
    check(woke, 'was never woken up');
    check(bodies.length > 0, 'nothing at the foot of the bed');
    privateCheck(t);
    return `slept, woken, figure at ${bodies[0].pos.floored()}`;
});

test('bed:steal (your bed ends up in a chest)', async () => {
    await S.cmd('time set 1000');
    await S.cmd(`spawnpoint Alex ${BASE.bedHead.x} ${BASE.bedHead.y} ${BASE.bedHead.z}`);
    await tp(A, BASE.bedHead.x + 30, -60, BASE.bedHead.z);
    const out = await cue('cue bed Alex steal', 1500);
    const gone = await execIf(`block ${BASE.bedHead.x} -60 ${BASE.bedHead.z} minecraft:air`)
        && await execIf(`block ${BASE.bedFoot.x} -60 ${BASE.bedFoot.z} minecraft:air`);
    const chests = [];
    for (const c of [BASE.stealChest, BASE.chest]) {
        const d = await S.cmd(`data get block ${c.x} ${c.y} ${c.z} Items`, 300);
        if (/red_bed/.test(d)) chests.push(c.toString());
    }
    check(gone, 'bed still there. Console: ' + out);
    check(chests.length === 1, 'bed not found in exactly one chest: ' + chests + ' Console: ' + out);
    // Put the bed back for later tests.
    await S.cmd(`setblock ${BASE.bedFoot.x} -60 ${BASE.bedFoot.z} minecraft:red_bed[facing=south,part=foot]`);
    await S.cmd(`setblock ${BASE.bedHead.x} -60 ${BASE.bedHead.z} minecraft:red_bed[facing=south,part=head]`);
    return `${out} -> in chest at ${chests[0]}`;
});

test('trap:lightsout (torches go out, only for Alex)', async () => {
    await S.cmd('time set 1000');
    await tp(A, 400, CAVE.room.floor, 2);
    await tp(B, 401, CAVE.room.floor, 3);   // Sam stands right next to Alex: must see nothing
    const t = A.mark();
    const out = await cue('cue trap Alex lightsout', 8000);
    const off = A.blocksSince(t).filter(b => b.name === 'air');
    check(off.length >= 3, `only ${off.length} torches went out. Console: ${out}`);
    const real = await execIf(`block ${off[0].pos.x} ${off[0].pos.y} ${off[0].pos.z} minecraft:torch`);
    check(real, 'the torch was really removed from the world');
    privateCheck(t, new Vec3(400, CAVE.room.floor, 0));
    await tp(B, -40, -60, -40);
    return `${off.length} torches out for Alex only`;
});

test('trap:ore (fake diamonds, floor drops when you reach them)', async () => {
    await sleep(4000);
    await tp(A, 404, CAVE.room.floor, 3);
    const t = A.mark();
    const out = await cue('cue trap Alex ore', 1500);
    const ore = A.blocksSince(t).find(b => b.name.includes('diamond_ore'));
    check(ore, 'no fake ore. Console: ' + out);
    const realIsStone = await execIf(`block ${ore.pos.x} ${ore.pos.y} ${ore.pos.z} minecraft:stone`);
    check(realIsStone, 'the ore is real');
    // Walk to the ore.
    const y0 = A.bot.entity.position.y;
    let stand = null;
    for (const d of [[1, 0], [-1, 0], [0, 1], [0, -1]]) {
        for (const dy of [0, -1]) {
            const p = ore.pos.offset(d[0], dy, d[1]);
            if (A.blockAt(p) === 'air' && A.blockAt(p.offset(0, 1, 0)) === 'air' && A.blockAt(p.offset(0, -1, 0)) !== 'air') stand = stand || p;
        }
    }
    check(stand, 'no air beside the ore to stand in');
    await walk(A, new Vec3(stand.x + 0.5, 0, stand.z + 0.5), 8000);
    const fell = await A.waitUntil(() => A.bot.entity.position.y < y0 - 2, 8000);
    privateCheck(t, ore.pos);
    check(fell, `did not fall: stood at ${A.bot.entity.position.floored()} next to ore ${ore.pos}. Console: ${out}`);
    return `ore at ${ore.pos}; reached it -> floor dropped, fell to y=${A.bot.entity.position.y.toFixed(0)}, hp=${A.bot.health}`;
});

test('trap:ore-mine (start mining the fake diamonds: floor drops under you)', async () => {
    await S.cmd('effect give Alex minecraft:instant_health 1 10');
    await S.cmd(`fill ${CAVE.room.x1} ${CAVE.room.floor - 2} ${CAVE.room.z1} ${CAVE.room.x2} ${CAVE.room.floor - 1} ${CAVE.room.z2} minecraft:stone`, 600);
    await tp(A, 400.5, CAVE.room.floor, 0.5);
    await sleep(1500);
    const t = A.mark();
    const out = await cue('cue trap Alex ore', 1500);
    const ore = A.blocksSince(t).find(b => b.name.includes('diamond_ore'));
    check(ore, 'no fake ore. Console: ' + out);
    // Get within reach but not onto the trigger spot, then mine it.
    const c = ore.pos.offset(0.5, 0.5, 0.5);
    for (let i = 0; i < 20 && A.bot.entity.position.offset(0, 1.6, 0).distanceTo(c) > 3.8; i++) {
        const p = A.bot.entity.position, d = c.minus(p);
        const n = Math.max(0.01, Math.hypot(d.x, d.z));
        await S.cmd(`tp Alex ${p.x + d.x / n * 0.7} ${p.y} ${p.z + d.z / n * 0.7}`, 200);
    }
    const y0 = A.bot.entity.position.y;
    const dist = A.bot.entity.position.distanceTo(c).toFixed(1);
    A.bot.dig(A.bot.blockAt(ore.pos), true).catch(() => {});
    const fell = await A.waitUntil(() => A.bot.entity.position.y < y0 - 2, 6000);
    A.bot.stopDigging();
    check(fell, `mined the ore from ${dist} blocks away and nothing happened. Console: ${out}`);
    return `mined from ${dist} blocks away -> fell to y=${A.bot.entity.position.y.toFixed(0)}, hp=${A.bot.health}`;
});

test('trap:collapse (round 1 leaves you at one heart)', async () => {
    await S.cmd('effect clear Alex');
    await S.cmd('effect give Alex minecraft:instant_health 1 10');
    await S.cmd(`fill ${CAVE.room.x1} ${CAVE.room.floor - 2} ${CAVE.room.z1} ${CAVE.room.x2} ${CAVE.room.floor - 1} ${CAVE.room.z2} minecraft:stone`, 600);
    await tp(A, 397, CAVE.room.floor, -3);
    await sleep(1000);
    const y0 = A.bot.entity.position.y;
    const out = await cue('cue trap Alex collapse', 8000);
    const fell = await A.waitUntil(() => A.bot.entity.position.y < y0 - 3, 8000);
    await sleep(2000);
    check(fell, 'Alex did not fall. Console: ' + out);
    check(A.bot.health > 0, 'Alex died in round 1');
    return `fell to y=${A.bot.entity.position.y.toFixed(0)}, hp=${A.bot.health}`;
});

test('trap:sealed (tunnel fills behind you)', async () => {
    await S.cmd('effect give Alex minecraft:instant_health 1 10');
    await S.cmd(`fill ${CAVE.tunnel.x1} ${CAVE.tunnel.y} ${CAVE.tunnel.z} ${CAVE.tunnel.x2} ${CAVE.tunnel.y + 1} ${CAVE.tunnel.z} minecraft:air`, 400);
    await tp(A, 405.5, CAVE.room.floor, 0.5, -90);
    await walk(A, new Vec3(418.5, 0, 0.5), 12000);
    await sleep(2500);   // a real player pauses; the seal uses where they were 3-20 s ago, 5-12 blocks back
    const t = A.mark();
    const out = await cue('cue trap Alex sealed', 3000);
    const placed = A.blocksSince(t).filter(b => b.name !== 'air' && b.name !== 'torch');
    let sealed = 0;
    for (let x = CAVE.tunnel.x1; x < 418; x++) if (!(await execIf(`block ${x} ${CAVE.tunnel.y} 0 minecraft:air`))) sealed++;
    check(sealed > 0, `nothing sealed in the tunnel. Alex at ${A.bot.entity.position.floored()}; blocks placed: ${JSON.stringify(placed.map(b => b.pos.toString() + ' ' + b.name))}. Console: ${out}`);
    return `${sealed} tunnel blocks filled behind Alex at x=${A.bot.entity.position.x.toFixed(1)}`;
});

test('trap:echo', async () => {
    await tp(A, 386.5, CAVE.hall.y, -15.5);
    const out = await cue('cue echo Alex', 500);
    const t = A.mark();
    await walk(A, new Vec3(386.5, 0, 0), 10000);
    await sleep(2500);
    const s = A.soundsSince(t);
    check(s.length > 0, 'no echo footsteps. Console: ' + out);
    return `${out} | ${JSON.stringify(counts(s))}`;
});

test('haunt:behind-you (turn around: jumpscare)', async () => {
    await S.cmd('effect clear Alex');
    await tp(A, 386.5, CAVE.hall.y, 0.5, 180);   // facing north, dark hall
    await sleep(1000);
    const t = A.mark();
    const out = await cue('cue haunt Alex behind-you', 2500);
    const bodies = moddedSpawns(A, t);
    check(bodies.length > 0, 'nothing behind Alex. Console: ' + out);
    const body = bodies[0];
    const t2 = A.mark();
    await A.lookAt(body.pos.offset(0, 1.6, 0));
    await sleep(3000);
    const s = counts(A.soundsSince(t2));
    const effects = A.since(t2, 'entity_effect').length;
    check(Object.keys(s).some(k => /ghast|scream|bell/.test(k)) || effects > 0, 'no jumpscare when Alex turned around: ' + JSON.stringify(s));
    check(removed(A, t2, body.id), 'the body never left after the jumpscare');
    privateCheck(t);
    return `body ${body.pos.distanceTo(A.bot.entity.position).toFixed(1)} blocks behind; on turn: ${JSON.stringify(s)}, effects ${effects}`;
});

test('haunt:follower (on your trail, closer when you look away)', async () => {
    await S.cmd('effect clear Alex');
    await tp(A, 386.5, CAVE.hall.y, -17.5, 0);
    await walk(A, new Vec3(386.5, 0, 16.5), 15000);   // 34 blocks south along the hall
    const t = A.mark();
    const out = await cue('cue haunt Alex follower', 1500);
    const bodies = moddedSpawns(A, t);
    check(bodies.length > 0, 'no follower. Console: ' + out);
    const body = bodies[0];
    const start = body.pos.distanceTo(A.bot.entity.position);
    // Keep looking ahead (away from it) and wait for it to close in.
    await A.look(0, 0);
    const caught = await A.waitUntil(() => removed(A, t, body.id), 60000, 500);
    const s = counts(A.soundsSince(t));
    check(caught, 'the follower never reached Alex in 60 s');
    privateCheck(t);
    return `started ${start.toFixed(0)} blocks behind; reached Alex; sounds ${JSON.stringify(s)}`;
});

test('haunt:torch', async () => {
    await tp(A, 397.5, CAVE.room.floor, 0.5, -90);   // facing east, torch at 404 0... and 396 0 behind
    await S.cmd(`fill ${CAVE.room.x1} ${CAVE.room.floor - 2} ${CAVE.room.z1} ${CAVE.room.x2} ${CAVE.room.floor - 1} ${CAVE.room.z2} minecraft:stone`, 400);
    for (const [x, z] of [[393, -5], [407, -5], [393, 5], [407, 5], [400, -5], [400, 5], [396, 0], [404, 0]]) {
        await S.cmd(`setblock ${x} ${CAVE.room.floor} ${z} minecraft:torch`, 60);
    }
    await tp(A, 401.5, CAVE.room.floor, 0.5, -90);
    const t = A.mark();
    const out = await cue('cue haunt Alex torch', 4000);
    check(/Cued/.test(out), 'cue failed: ' + out);
    const flick = A.blocksSince(t);
    check(flick.length >= 2, 'no flicker');
    return `${flick.length} torch updates`;
});

test('lure (you call yourself over)', async () => {
    await tp(A, BASE.build.x + 60, -60, BASE.build.z);
    const t = A.mark();
    const out = await cue('cue lure Alex Alex', 3000);
    const chat = A.chatSince(t);
    return `console: ${out} | Alex: ${chat.join(' / ')} | sounds ${JSON.stringify(counts(A.soundsSince(t)))}`;
}, { soft: true });

test('standin (Sam leaves, "Sam" comes back)', async () => {
    await tp(A, 0, -60, 0);
    B.quit();
    await sleep(2500);
    const t = A.mark();
    const out = await cue('cue standin Sam', 2000);
    check(/start|cue|Sam/i.test(out), 'cue failed: ' + out);
    const joined = await A.waitUntil(() => A.chatSince(t).some(c => /Sam joined/.test(c)), 15000);
    const said = await A.waitUntil(() => A.chatSince(t).find(c => /<Sam>|Sam:|Sam »/.test(c)), 60000, 500);
    const bodies = moddedSpawns(A, t);
    await cue('cue end', 1000);
    B = new Bot('Sam');
    await B.join();
    check(joined, '"Sam joined the game" never shown');
    return `joined: yes; first line: ${said || '(none within 60 s)'}; bodies seen: ${bodies.length}`;
});

// ---------------------------------------------------------------- v0.7

function titlesSince(bot, t) { return bot.since(t, 'set_title_text').map(p => JSON.stringify(p.data.text)); }
function actionbarSince(bot, t) { return bot.since(t, /action_bar/).map(p => JSON.stringify(p.data.text)).slice(-3); }
function itemCount(bot, name) { return bot.bot.inventory.items().filter(i => i.name === name).reduce((n, i) => n + i.count, 0); }

test('v07:fairplay (minimap code on join)', async () => {
    const all = A.chat.map(c => c.text).join(' | ');
    const raw = A.packets.filter(p => /chat/.test(p.name)).map(p => JSON.stringify(p.data)).find(j => /theatre/i.test(j));
    check(/theatre is open/i.test(all) || raw, 'no fair-play line for Alex: ' + all.slice(0, 200)
        + ' | chat packets: ' + A.packets.filter(p => /chat/.test(p.name)).slice(0, 3).map(p => p.name + JSON.stringify(p.data).slice(0, 150)).join(' ; '));
    check(!raw || /\u00a7|§/.test(raw), 'fair-play code missing from the line: ' + raw);
    return 'join line present' + (raw ? ': ' + raw.slice(0, 160) : '');
});

test('v07:book on screen (full inventory: opened, never dropped)', async () => {
    await cue('cue end', 300);
    await tp(A, 0, -60, -60);
    await S.cmd('clear Alex');
    await S.cmd('give Alex minecraft:cobblestone 2304', 1200);
    const t = A.mark();
    const out = await cue('cue haunt Alex notes', 1500);
    await sleep(1000);
    const { mcData } = require('./lib');
    const opened = A.since(t, 'open_book').length;
    const dropped = A.since(t, 'spawn_entity').filter(p => mcData.entities[p.data.type] && mcData.entities[p.data.type].name === 'item').length;
    const book = itemCount(A, 'written_book');
    await S.cmd('clear Alex');
    check(opened > 0, 'book not opened on screen. Console: ' + out);
    check(dropped === 0, `${dropped} item(s) dropped on the ground`);
    check(book === 0, 'a book got into a full inventory?');
    return `opened on screen, nothing dropped (${out})`;
});

test('v07:bed clone rises when the bed is broken', async () => {
    await cue('cue end', 300);
    await S.cmd('time set 18000');
    await tp(A, BASE.bedFoot.x + 0.5, -60, BASE.bedFoot.z - 1.5);
    await sleep(3000);
    await cue('cue bed Alex occupied');
    const t = A.mark();
    try { await A.bot.sleep(A.bot.blockAt(BASE.bedHead)); } catch (e) { /* refused: expected */ }
    const body = await A.waitUntil(() => moddedSpawns(A, t)[0], 4000);
    check(body, 'no body in the bed');
    const t2 = A.mark();
    await S.cmd(`setblock ${BASE.bedHead.x} -60 ${BASE.bedHead.z} minecraft:air`, 300);
    const gone = await A.waitUntil(() => removed(A, t2, body.id), 8000);
    const meta = A.since(t2, 'entity_metadata').filter(p => p.data.entityId === body.id).length;
    const sounds = counts(A.soundsSince(t2));
    await S.cmd(`setblock ${BASE.bedFoot.x} -60 ${BASE.bedFoot.z} minecraft:red_bed[facing=south,part=foot]`);
    await S.cmd(`setblock ${BASE.bedHead.x} -60 ${BASE.bedHead.z} minecraft:red_bed[facing=south,part=head]`);
    await S.cmd('time set 1000');
    check(gone, 'the body stayed after the bed was gone');
    check(meta > 0, 'it never sat up (no pose/metadata change before leaving)');
    return `rose (${meta} metadata updates), then gone; sounds ${JSON.stringify(sounds)}`;
});

test('v07:split (Sam beside Alex; Alex sees another Sam waving)', async () => {
    await cue('cue end', 300);
    await S.cmd('time set 1000');
    await tp(A, 0, -60, -80, 180);
    await tp(B, 2, -60, -80, 180);
    await sleep(800);
    const t = A.mark();
    const out = await cue('cue haunt Alex split', 2000);
    const bodies = moddedSpawns(A, t);
    check(bodies.length > 0, 'no waving figure. Console: ' + out);
    privateCheck(t);
    return `figure ${bodies[0].pos.distanceTo(A.bot.entity.position).toFixed(0)} blocks away; Sam saw nothing`;
});

test('v07:death lie (death message and a body; Sam is fine)', async () => {
    await cue('cue end', 300);
    await tp(A, 0, -60, -80, 180);
    await tp(B, -60, -60, -60);
    await sleep(500);
    const t = A.mark();
    const out = await cue('cue haunt Alex fake-death', 2000);
    const chat = A.chatSince(t);
    const bodies = moddedSpawns(A, t);
    check(chat.some(c => /Sam/.test(c)), 'no death message. Console: ' + out + ' chat: ' + chat);
    check(!B.chatSince(t).some(c => /Sam (was|died|fell|drowned|tried)/.test(c)), 'PRIVACY: Sam saw the death message');
    privateCheck(t);
    return `"${chat.find(c => /Sam/.test(c))}", body: ${bodies.length ? bodies[0].pos.floored() : 'none (message only)'}`;
});

test('v07:false advancement', async () => {
    const t = A.mark();
    const out = await cue('cue haunt Alex advancement', 1500);
    const chat = A.chatSince(t);
    const line = chat.find(c => /Sam has (made|reached|completed)/.test(c));
    check(line, 'no fake advancement. Console: ' + out + ' chat: ' + chat);
    check(!B.chatSince(t).some(c => /has (made|reached|completed)/.test(c)), 'PRIVACY: Sam saw it');
    return line;
});

test('v07:compass named after Sam (and a sign where it points)', async () => {
    const t = A.mark();
    const out = await cue('cue haunt Alex compass', 1500);
    const compass = await A.waitUntil(() => A.bot.inventory.items().find(i => i.name === 'compass'), 3000);
    check(compass, 'no compass. Console: ' + out);
    let detail = `compass ${JSON.stringify(compass.customName || compass.displayName).slice(0, 120)}`;
    const lt = (compass.components || []).find(c => /lodestone/.test(c.type));
    const loc = lt && lt.data && (lt.data.globalPosition || lt.data.target || {}).location;
    if (loc) {
        await tp(A, loc.x + 10, -60, loc.z + 10);
        await sleep(3000);
        const sign = A.blocksSince(t).find(b => /sign/.test(b.name));
        detail += sign ? `; found ${sign.name} at ${sign.pos}` : '; no sign seen near the target';
    } else detail += '; (target not readable by the bot)';
    await S.cmd('clear Alex minecraft:compass');
    return detail;
});

test('v07:forgery (a sign or a book in Sam\'s words)', async () => {
    await tp(A, 0, -60, -80, 180);
    const t = A.mark();
    const out = await cue('cue haunt Alex forgery', 2000);
    check(/Cued/.test(out), 'forgery failed: ' + out);
    const sign = A.blocksSince(t).find(b => /sign/.test(b.name));
    return sign ? `${sign.name} at ${sign.pos}` : 'book placed in a chest (' + out + ')';
});

test('v07:comedy (a bow, or a dance behind your back)', async () => {
    await cue('cue end', 300);
    await tp(A, 0, -60, -80, 180);
    await tp(B, 0, -60, -70, 180);
    await sleep(800);
    const t = A.mark();
    const out = await cue('cue comedy Alex', 1500);
    await sleep(1000);
    const a = moddedSpawns(A, t), b = moddedSpawns(B, t);
    check(a.length + b.length > 0, 'nothing appeared. Console: ' + out);
    check(!(a.length && b.length), 'both of them saw it');
    return a.length ? `bow: Alex saw their own double ${a[0].pos.distanceTo(A.bot.entity.position).toFixed(0)} blocks away; sounds ${JSON.stringify(counts(A.soundsSince(t)))}`
        : 'dance: Sam saw a second Alex behind Alex; Alex saw nothing';
});

test('v07:cue greeting performed (crouch at Sam while watched, then vanish)', async () => {
    await cue('cue end', 300);
    await S.cmd('clear Alex');
    await tp(B, 0.5, -60, -99.5, 0);       // Sam faces south
    await tp(A, 0.5, -60, -96.5, 180);     // Alex 3 blocks south, faces Sam
    await sleep(800);
    const t = A.mark();
    const out = await cue('cue dare Alex greeting', 1500);
    check(/written/i.test(out), 'no cue: ' + out);
    check(A.since(t, 'open_book').length > 0, 'the cue card never opened');
    check(B.chatSince(t).length === 0, 'PRIVACY: Sam got ' + B.chatSince(t));
    await B.lookAt(A.bot.entity.position.offset(0, 1.5, 0));
    for (let i = 0; i < 5; i++) {
        A.bot.setControlState('sneak', true); await sleep(400);
        A.bot.setControlState('sneak', false); await sleep(400);
    }
    await sleep(600);
    await tp(A, 386.5, CAVE.hall.y, 0.5);   // gone: far away, behind stone
    const done = await A.waitUntil(() => titlesSince(A, t).some(x => /Bravo/.test(x)), 5000);
    const diamonds = itemCount(A, 'diamond');
    check(done, 'never performed. titles: ' + titlesSince(A, t) + ' actionbar: ' + actionbarSince(A, t));
    check(diamonds >= 4, 'reward missing: ' + diamonds + ' diamonds');
    return `card opened, performed, ${diamonds} diamonds; perk: ${A.chatSince(t).slice(-2).join(' / ')}`;
});

test('v07:cue touch blown (hit Sam while Sam faces you)', async () => {
    await tp(B, 0.5, -60, -99.5, 0);
    await tp(A, 0.5, -60, -97.5, 180);
    await sleep(800);
    const t = A.mark();
    const out = await cue('cue dare Alex touch', 1500);
    check(/written/i.test(out), 'no cue: ' + out);
    const sam = A.bot.players.Sam && A.bot.players.Sam.entity;
    check(sam, 'Alex cannot see Sam');
    await A.lookAt(sam.position.offset(0, 1.5, 0));
    A.bot.attack(sam);
    const blown = await A.waitUntil(() => titlesSince(A, t).some(x => /blown/i.test(x)), 4000);
    check(blown, 'not blown. titles: ' + titlesSince(A, t) + ' actionbar: ' + actionbarSince(A, t));
    return titlesSince(A, t).join(' | ') + ' / ' + A.chatSince(t).slice(-1);
});

test('v07:cue generated from the moment (any kind)', async () => {
    await tp(B, 0.5, -60, -99.5, 0);
    await tp(A, 0.5, -60, -80.5, 180);
    const t = A.mark();
    const out = await cue('cue dare Alex', 1500);
    check(/written/i.test(out), 'no cue fits: ' + out);
    const card = A.chatSince(t).find(c => /Your cue/.test(c));
    check(card, 'no cue line in chat');
    await sleep(2000);
    const bar = actionbarSince(A, t);
    await cue('cue end', 500);
    return `${card} | ${bar.slice(-1)}`;
});

test('v07:nightfall title card + event log', async () => {
    const t = A.mark();
    await S.cmd('time set ' + (24000 * 7 + 14000), 3000);
    const card = await A.waitUntil(() => titlesSince(A, t).find(x => /ACT/.test(x)), 4000);
    await S.cmd('time set 1000', 1500);
    await cue('cue end', 500);   // nightfall may have handed someone a cue: don't let it leak into later tests
    check(card, 'no title card. titles: ' + titlesSince(A, t));
    const log = path.join(__dirname, 'server', 'world', 'understudy', 'events.log');
    check(fs.existsSync(log), 'no events.log');
    const lines = fs.readFileSync(log, 'utf8').trim().split('\n');
    check(lines.some(l => /ACT/.test(l)), 'title card not in the event log');
    return `${card} | events.log: ${lines.length} lines, last: ${lines[lines.length - 1]}`;
});

test('director runs by itself (creator intensity, alone in the dark)', async () => {
    await cue('intensity creator');
    await tp(B, -300, -60, -300);
    await tp(A, 386.5, CAVE.hall.y, 0.5);
    const t = A.mark();
    const log = [];
    const sLen = S.lines.length;
    for (let i = 0; i < 10; i++) {
        await sleep(15000);
        const out = await S.cmd('understudy dread Alex', 400);
        log.push(out.split('\n')[0]);
        // Wander a little so it isn't a statue.
        await walk(A, new Vec3(386.5, 0, (i % 2 ? -10 : 10)), 6000);
    }
    const scares = S.lines.slice(sLen).filter(l => /Playbill|only Alex|haunt|scare/i.test(l));
    const bodies = moddedSpawns(A, t).length;
    const sounds = A.soundsSince(t).length;
    await cue('intensity standard');
    check(log.some(l => /build|peak|relax/.test(l)), 'the director never left the quiet phase: ' + log.join(' || '));
    return `dread over 3 min: ${log.map(l => l.replace(/^.*dread/, 'dread')).join(' -> ')} | bodies ${bodies}, sounds ${sounds}`;
}, { slow: true });

test('curtain (finale hunt; Spotlight it 3 times)', async () => {
    await S.cmd('effect give Alex minecraft:resistance 600 4');
    await S.cmd('effect give Sam minecraft:resistance 600 4');
    await S.cmd('time set 1000');
    await tp(A, 20, -60, 20);
    await tp(B, 22, -60, 22);
    const t = A.mark();
    const out = await cue('cue curtain Sam', 2000);
    const body = await A.waitUntil(() => moddedSpawns(A, t)[0], 20000);
    check(body, 'no Understudy appeared. Console: ' + out);
    const titles = () => A.since(t, 'set_title_text').map(p => JSON.stringify(p.data.text));
    // Walk up to it: it should drop the act ("line?", true form, OFF BOOK) and the Spotlight appears.
    const ent = () => A.bot.entities[body.id];
    for (let i = 0; i < 20 && !titles().some(x => /OFF BOOK/.test(x)); i++) {
        if (ent()) await walk(A, ent().position, 1500); else await sleep(500);
    }
    check(titles().some(x => /OFF BOOK/.test(x)), 'never went OFF BOOK. titles: ' + titles());
    const { mcData } = require('./lib');
    const light = await A.waitUntil(() => A.bot.inventory.items().find(i => !mcData.items[i.type] || /spotlight/.test(i.name || '')), 5000);
    check(light, 'no Spotlight given. items: ' + A.bot.inventory.items().map(i => i.name + '#' + i.type));
    await A.bot.equip(light, 'hand');
    let uses = 0;
    for (let i = 0; i < 60 && !titles().some(x => /CURTAIN/.test(x)); i++) {
        const e = Object.values(A.bot.entities).find(x => x.id !== A.bot.entity.id && x.position.distanceTo(A.bot.entity.position) < 30
            && (x.id === body.id || !mcData.entities[x.entityType] || x.name === undefined || x.type === 'other'));
        if (e) {
            await A.lookAt(e.position.offset(0, 1.5, 0));
            A.bot.activateItem();
            uses++;
            await sleep(150);
            A.bot.deactivateItem();
        }
        await sleep(800);
    }
    const curtain = titles().some(x => /CURTAIN/.test(x));
    check(curtain, `no CURTAIN after ${uses} Spotlight uses. titles: ${titles().join(' | ')}; alive=${A.bot.health > 0}, gm=${A.bot.game.gameMode}`);
    return `OFF BOOK -> Spotlight x${uses} -> CURTAIN. titles: ${titles().join(' | ')}`;
}, { soft: false });

// ---------------------------------------------------------------- runner

(async () => {
    console.log('Jar: ' + JAR);
    S = new Server(JAR);
    const started = Date.now();
    await S.start();
    console.log(`Server up in ${((Date.now() - started) / 1000).toFixed(0)} s`);
    await buildWorld(S);
    A = new Bot('Alex');
    B = new Bot('Sam');
    await A.join();
    await B.join();
    await S.cmd('op Alex');
    await A.say('/understudy consent all');
    await B.say('/understudy consent all');
    await S.cmd('understudy danger lethal');
    const linesBefore = S.lines.length;

    for (const tc of TESTS) {
        if (FILTER.length && !FILTER.some(f => tc.name.includes(f)) && tc.name !== 'learning') continue;
        process.stdout.write(`- ${tc.name} ... `);
        const t0 = Date.now();
        try {
            const detail = await Promise.race([tc.fn(), sleep(tc.opts.slow ? 480000 : 240000).then(() => { throw new Error('timed out'); })]);
            results.push({ name: tc.name, ok: true, detail });
            console.log(`PASS (${((Date.now() - t0) / 1000).toFixed(0)}s)\n    ${detail}`);
        } catch (e) {
            results.push({ name: tc.name, ok: false, soft: tc.opts.soft, detail: e.message });
            console.log(`${tc.opts.soft ? 'WARN' : 'FAIL'} (${((Date.now() - t0) / 1000).toFixed(0)}s)\n    ${e.message}`);
        }
        A.bot.clearControlStates();
    }

    const errors = S.errorsSince(linesBefore);
    A.quit(); B.quit();
    await S.stop();
    const fail = results.filter(r => !r.ok && !r.soft);
    console.log(`\n${results.filter(r => r.ok).length}/${results.length} passed, ${fail.length} failed.`);
    if (errors.length) console.log('Server errors/warnings during tests:\n  ' + errors.slice(0, 30).join('\n  '));
    fs.mkdirSync(path.join(__dirname, 'out'), { recursive: true });
    fs.writeFileSync(path.join(__dirname, 'out', 'results.json'), JSON.stringify({ results, errors }, null, 2));
    fs.writeFileSync(path.join(__dirname, 'out', 'server.log'), S.lines.join('\n'));
    process.exit(fail.length ? 1 : 0);
})().catch(async e => {
    console.error(e);
    if (S) await S.stop();
    process.exit(2);
});
