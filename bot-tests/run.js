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
        .filter(f => /^understudy-.*\.jar$/.test(f) && !f.includes('sources'))
        .sort((a, b) => b.localeCompare(a, 'en', { numeric: true }))[0]);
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
    check(/\d+ blocks (north|south|east|west)/.test(out), 'the stage manager was not told where it stands: ' + out);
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

for (const scare of ['hiss']) {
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
    await tp(B, BASE.door.x - 3.5, -60, BASE.door.z);
    const t = A.mark();
    const out = await cue('cue haunt Alex knock', 6000);
    check(/Cued/.test(out), 'cue failed: ' + out);
    const s = A.soundsSince(t);
    check(s.filter(name => name==='block.wood.hit').length===3, 'expected three knocks: ' + s);
    const door = A.blocksSince(t).filter(b => b.name.includes('door'));
    check(door.length === 0, 'the door changed on Alex\'s screen (cut in 0.8): ' + door.length);
    check(!B.soundsSince(t).includes('block.wood.hit'), 'PRIVACY: nearby Sam heard the door knocks');
    return `sounds ${JSON.stringify(counts(s))}, door untouched`;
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
    // 0.8: the refusal only lasts one try, so the night can still be skipped.
    await sleep(1500);
    let err2 = '';
    try { await A.bot.sleep(A.bot.blockAt(BASE.bedHead)); } catch (e) { err2 = e.message; }
    const slept = await A.waitUntil(() => A.bot.isSleeping, 3000);
    check(slept, 'the second try was refused too: ' + err2);
    try { await A.bot.wake(); } catch (e) { /* ignore */ }
    await sleep(800);
    return `refused (${err || chat.join(' / ')}), body at ${bodies[0].pos.floored()}; second try slept`;
});

test('bed:wake (wakes you, it stands at the foot of the bed)', async () => {
    await S.cmd('time set 42000');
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

test('trap:collapse (round 1 leaves you at four hearts or more)', async () => {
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
    check(A.bot.health >= 8, 'round 1 trap left Alex below four hearts: hp=' + A.bot.health);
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

test('qa:behind-you-wall (a wall at your back: it stands beside you instead)', async () => {
    await cue('cue end', 500);
    await S.cmd('effect clear Alex');
    const h = CAVE.hall;
    await S.cmd(`fill ${h.x1} ${h.y} 1 ${h.x2} ${h.y + 2} 3 minecraft:stone`, 500);
    try {
        await tp(A, 386.5, h.y, 0.5, 180);   // facing north, the wall right behind (south)
        await sleep(1000);
        const t = A.mark();
        const out = await cue('cue haunt Alex behind-you', 2500);
        const bodies = moddedSpawns(A, t);
        check(bodies.length > 0, 'nothing appeared with a wall behind Alex. Console: ' + out);
        check(bodies[0].pos.z < 1, 'it was placed inside or beyond the wall: ' + bodies[0].pos);
        privateCheck(t);
        return `stood at ${bodies[0].pos.floored()} with the wall at z=1`;
    } finally {
        await cue('cue end', 500);
        await S.cmd(`fill ${h.x1} ${h.y} 1 ${h.x2} ${h.y + 2} 3 minecraft:air`, 500);
    }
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

test('v08:standin covers for a friend who is far away (Sam never sees it)', async () => {
    await cue('cue end', 500);
    await tp(A, 0, -60, 0);
    await tp(B, 600, -60, 600);   // 800+ blocks away: "away"
    await sleep(1500);
    const tA = A.mark(), tB = B.mark();
    const out = await cue('cue standin Sam', 2000);
    check(/start|cue|Sam/i.test(out) && !/online and with the others/.test(out), 'cue failed: ' + out);
    const body = await A.waitUntil(() => moddedSpawns(A, tA)[0], 15000);
    check(body, 'Alex never saw a Stand-In. Console: ' + out);
    check(!A.chatSince(tA).some(c => /Sam joined/.test(c)), 'a fake "Sam joined" while the real Sam is online');
    check(moddedSpawns(B, tB).length === 0, 'Sam saw their own Stand-In');
    // Sam comes back: the Stand-In leaves.
    await tp(B, 2, -60, 2);
    const gone = await A.waitUntil(() => removed(A, tA, body.id), 8000);
    await cue('cue end', 500);
    check(gone, 'the Stand-In stayed after the real Sam came back');
    return `Alex saw "Sam" at ${body.pos.floored()} while Sam was 800 blocks away; it left when Sam came back`;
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
    await S.cmd('time set 66000');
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

test('v07:forgery (a sign or a book in Sam\'s words)', async () => {
    await tp(A, 0, -60, -80, 180);
    const t = A.mark();
    const out = await cue('cue haunt Alex forgery', 2000);
    check(/Cued/.test(out), 'forgery failed: ' + out);
    const sign = A.blocksSince(t).find(b => /sign/.test(b.name));
    return sign ? `${sign.name} at ${sign.pos}` : 'book placed in a chest (' + out + ')';
});

test('v07:nightfall title card + event log', async () => {
    const t = A.mark();
    await S.cmd('time set ' + (24000 * 7 + 14000), 3000);
    const card = await A.waitUntil(() => titlesSince(A, t).find(x => /ACT/.test(x)), 4000);
    await S.cmd('time set 1000', 1500);
    await cue('cue end', 500);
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

// ---------------------------------------------------------------- v0.8: the Unmasking

const UNMASK = { x: 100, z: -100 };
const TORCHES = [[4, 0], [-4, 0], [0, 4], [0, -4], [3, 3]].map(([dx, dz]) => new Vec3(UNMASK.x + dx, -60, UNMASK.z + dz));

function titlesOf(bot, t) { return bot.since(t, 'set_title_text').map(p => JSON.stringify(p.data.text)); }

test('v08:unmasking (heartbeat, flickering lights, expose it, bring it down, lights back)', async () => {
    await cue('cue end', 500);
    await S.cmd('time set 18000');
    await S.cmd('effect give Alex minecraft:resistance 600 4');
    await S.cmd('effect give Sam minecraft:resistance 600 4');
    await S.cmd('effect give Alex minecraft:saturation 600 1');
    await S.cmd('clear Alex');
    await S.cmd('give Alex minecraft:netherite_sword');
    await tp(A, UNMASK.x + 0.5, -60, UNMASK.z + 0.5);
    await tp(B, UNMASK.x + 2.5, -60, UNMASK.z + 1.5);
    await sleep(1500);
    for (const pos of TORCHES) {
        const placed = await S.cmd(`setblock ${pos.x} ${pos.y} ${pos.z} minecraft:torch`,250);
        check(!/not loaded/i.test(placed),'Unmasking torch fixture chunk was unloaded');
    }
    const t = A.mark();
    const out = await cue('cue unmasking', 1000);
    check(/Unmasking begins/.test(out), 'cue failed: ' + out);
    const titled = await A.waitUntil(() => titlesOf(A, t).some(x => /UNMASKING/.test(x)), 25000);
    check(titled, 'it never appeared (no title). titles: ' + titlesOf(A, t));
    const samId = () => (A.bot.players.Sam && A.bot.players.Sam.entity ? A.bot.players.Sam.entity.id : -1);
    const body = await A.waitUntil(() => moddedSpawns(A, t).find(x => x.id !== samId()), 5000);
    check(body, 'no clone appeared. Console: ' + out);
    const sounds = counts(A.soundsSince(t));
    const beats = Object.entries(sounds).filter(([k]) => /heartbeat/.test(k)).reduce((n, [, v]) => n + v, 0);
    check(beats >= 8, 'too few heartbeats before it appeared: ' + JSON.stringify(sounds));
    const effects = A.since(t, 'entity_effect').length;
    check(effects > 0, 'no darkness pulses');
    const flicker = A.blocksSince(t).filter(b => TORCHES.some(tp_ => tp_.equals(b.pos)) && b.name === 'air').length;
    check(flicker > 0, 'the torches never went out on Alex\'s screen');
    const guttered = A.blocksSince(t).filter(b => TORCHES.some(tp_ => tp_.equals(b.pos)) && b.name === 'soul_torch').length;
    check(guttered > 0, 'the torches never burned low (blue) before going out');
    const realTorch = await execIf(`block ${TORCHES[0].x} -60 ${TORCHES[0].z} minecraft:torch`);
    check(realTorch, 'a real torch was removed from the world');

    const { mcData } = require('./lib');
    const isLight = i => !mcData.items[i.type] || /spotlight/.test(i.name || '');
    const light = await A.waitUntil(() => A.bot.inventory.items().find(isLight), 5000);
    check(light, 'no Spotlight given');
    const sword = A.bot.inventory.items().find(i => i.name === 'netherite_sword');
    let lights = 0, swings = 0;
    const done = () => titlesOf(A, t).some(x => /LIGHTS COME BACK/.test(x));
    for (let i = 0; i < 80 && !done(); i++) {
        const e = A.bot.entities[body.id];
        if (!e) { await sleep(500); continue; }
        if (e.position.distanceTo(A.bot.entity.position) > 3) await walk(A, e.position, 1200);
        await A.bot.equip(A.bot.inventory.items().find(isLight), 'hand');
        await A.lookAt(e.position.offset(0, 1.5, 0));
        A.bot.activateItem(); await sleep(100); A.bot.deactivateItem();
        lights++;
        await A.bot.equip(sword, 'hand');
        for (let k = 0; k < 8 && !done(); k++) {
            const e2 = A.bot.entities[body.id];
            if (!e2) break;
            await A.lookAt(e2.position.offset(0, 1.5, 0));
            if (e2.position.distanceTo(A.bot.entity.position) <= 3.5) { A.bot.attack(e2); swings++; }
            else await walk(A, e2.position, 600);
            await sleep(650);
        }
        await sleep(2500);   // Spotlight cooldown
    }
    check(done(), `never brought down after ${lights} Spotlight uses and ${swings} swings. titles: ${titlesOf(A, t).join(' | ')}`);
    // No strobe: no blindness flashes on the beat, and the darkness is held, not re-applied every beat.
    const mine = A.since(t, 'entity_effect').filter(p => p.data.entityId === A.bot.entity.id);
    const blind = mine.filter(p => p.data.effectId === 14).length;
    const dark = mine.filter(p => p.data.effectId === 32).length;
    const allBeats = A.soundsSince(t).filter(x => /heartbeat/.test(x)).length;
    check(blind === 0, `${blind} blindness flashes during the fight`);
    check(dark * 3 < allBeats, `darkness re-applied ${dark} times over ${allBeats} beats`);
    await sleep(2500);
    const back = TORCHES.filter(tp_ => A.blockAt(tp_) === 'torch').length;
    check(back === TORCHES.length, `only ${back}/${TORCHES.length} torches back on Alex's screen`);
    const season = await cue('season', 500);
    return `heartbeats ${beats}, effects ${effects}, flickers ${flicker}; Spotlight x${lights}, swings ${swings}; torches back; ${season}`;
});

test('v08:blackout (no death; wake elsewhere; your things are in one of the chests)', async () => {
    await cue('cue end', 500);
    await S.cmd('effect clear Alex');
    await S.cmd('gamerule keepInventory false');
    await S.cmd('effect give Sam minecraft:resistance 600 4');
    await S.cmd('clear Alex');
    await S.cmd('give Alex minecraft:diamond_sword[minecraft:damage=17]');
    await S.cmd('give Alex minecraft:apple 7');
    await S.cmd('give Alex minecraft:stick 2176'); // fills the remaining 34 main slots
    await S.cmd('item replace entity Alex armor.head with minecraft:iron_helmet');
    await tp(A, UNMASK.x + 30.5, -60, UNMASK.z + 0.5);
    await tp(B, UNMASK.x + 33.5, -60, UNMASK.z + 2.5);
    await sleep(1500);
    const start = A.bot.entity.position.clone();
    const t = A.mark();
    const out = await cue('cue unmasking', 1000);
    check(/Unmasking begins/.test(out), 'cue failed: ' + out);
    await sleep(1500);
    await S.cmd('damage Alex 200 minecraft:generic', 1500);
    await sleep(2500);
    const hp = A.bot.health;
    const moved = A.bot.entity.position.distanceTo(start);
    check(hp > 0, 'Alex died');
    check(hp <= 8, 'Alex wasn\'t left on low health: hp=' + hp);
    check(moved >= 8, 'Alex woke up where they fell (moved ' + moved.toFixed(1) + ')');
    const chests = [...new Map(A.blocksSince(t).filter(b => b.name === 'chest').map(b => [b.pos.toString(), b.pos])).values()];
    check(chests.length >= 1, 'no chests placed');
    const withItems = [];
    let sticksInChests = 0;
    for (const c of chests) {
        const d = await S.cmd(`data get block ${c.x} ${c.y} ${c.z} Items`, 300);
        sticksInChests += (d.match(/count: 64, Slot: \d+b, id: "minecraft:stick"/g) || []).length * 64;
        if (/diamond_sword/.test(d) && /apple/.test(d) && /17/.test(d)) withItems.push(c.toString());
    }
    check(sticksInChests>0 && itemCount(A,'stick')>0 && sticksInChests+itemCount(A,'stick')===2176,
        'full chest lost sticks: '+sticksInChests+' stored, '+itemCount(A,'stick')+' in inventory');
    const inventory = await S.cmd('data get entity Alex Inventory');
    check(/iron_helmet/.test(inventory),'overflow armor was lost');
    const told = A.chatSince(t).some(c => /one of the chests nearby/.test(c));
    await cue('cue end', 800);
    await S.cmd('gamerule keepInventory true');
    for (const c of chests) await S.cmd(`setblock ${c.x} ${c.y} ${c.z} minecraft:air`, 100);
    check(withItems.length === 1, `items found in ${withItems.length} chests (of ${chests.length})`);
    check(told, 'Alex was never told where the items went');
    return `hp ${hp}, woke ${moved.toFixed(0)} blocks away, ${chests.length} chests, damaged sword stayed intact, all 2176 sticks accounted for`;
});

test('qa:solo-unmasking-ends (alone: one blackout and it walks away, no loop)', async () => {
    await cue('cue end', 500);
    await cue('danger hurts');
    await S.cmd('effect clear Alex');
    await S.cmd('gamemode creative Sam');   // out of the cast for this one: Alex is alone
    await S.cmd('clear Alex');
    await S.cmd('give Alex minecraft:apple 3');
    await tp(A, UNMASK.x + 30.5, -60, UNMASK.z + 0.5);
    await sleep(1500);
    const t = A.mark();
    try {
        check(/Unmasking begins/.test(await cue('cue unmasking', 1000)), 'could not cue it alone');
        check(await A.waitUntil(() => titlesOf(A, t).some(x => /UNMASKING/.test(x)), 25000), 'the clone never appeared');
        await S.cmd('damage Alex 200 minecraft:generic', 1500);
        check(await A.waitUntil(() => titlesOf(A, t).some(x => /BLACKOUT/.test(x)), 5000), 'no blackout');
        check(await A.waitUntil(() => titlesOf(A, t).some(x => /WALKED AWAY/.test(x)), 8000),
            'it kept going after Alex, alone, blacked out. titles: ' + titlesOf(A, t).join(' | '));
        // A blackout during the warning ends it too (quietly: it never appeared).
        await cue('cue end', 500);
        const t2 = A.mark();
        check(/Unmasking begins/.test(await cue('cue unmasking', 1000)), 'could not cue it a second time');
        await sleep(1500);
        await S.cmd('damage Alex 200 minecraft:generic', 1500);
        await sleep(4500);
        const early = await cue('season', 600);
        check(!/active:|warning:/.test(early), 'a blackout during the warning left it running: ' + early);
        check(!titlesOf(A, t2).some(x => /UNMASKING/.test(x)), 'it still appeared after Alex blacked out in the warning');
        const season = await cue('season', 600);
        check(!/active:|warning:/.test(season), 'still running: ' + season);
        const chests = new Set(A.blocksSince(t).filter(b => b.name === 'chest').map(b => b.pos.toString()));
        check(chests.size <= 6, `${chests.size} chests for two blackouts: it blacked Alex out more than once per run`);
        for (const c of chests) { const [x, y, z] = c.replace(/[()]/g, '').split(',').map(Number); await S.cmd(`setblock ${x} ${y} ${z} minecraft:air`, 100); }
        return `blackout, then "it walked away"; a warning-time blackout ended it too; ${chests.size} chests over both`;
    } finally {
        await cue('cue end', 500);
        await S.cmd('gamemode survival Sam');
        await S.cmd('effect clear Alex');
    }
});

test('qa:unmasking-off (dark pressure and a blackout without mod damage)', async () => {
    await cue('cue end');
    await cue('danger off');
    await S.cmd('gamerule naturalRegeneration false');
    await S.cmd('effect clear Alex');
    await S.cmd('effect clear Sam');
    await S.cmd('effect give Alex instant_health 1 4');
    await S.cmd('effect give Alex saturation 1 4');
    await S.cmd('clear Alex');
    await S.cmd('give Alex iron_ingot 7');
    await tp(A,132.5,-60,-80.5);
    await tp(B,134.5,-60,-79.5);
    await sleep(1200);
    const health = A.bot.health, food = A.bot.food;
    const t = A.mark();
    try {
        check(/Unmasking begins/.test(await cue('cue unmasking')), 'could not start the non-damaging Unmasking');
        check(await A.waitUntil(() => titlesOf(A,t).some(x => /UNMASKING/.test(x)), 26000), 'clone warning never ended');
        // A regular active Unmasking would drain here and the clone has time to get to the group.
        await sleep(12500);
        check(A.bot.health===health && A.bot.food===food,'dark pressure or the clone changed health or food');
        const sprint = await S.cmd('tick sprint 5000');
        check(!/unknown|cannot/i.test(sprint),'could not advance to the timeout: '+sprint);
        check(await A.waitUntil(() => titlesOf(A,t).some(x => /BLACKOUT/.test(x)),45000),'timeout did not cause a blackout');
        check(A.bot.health===health && A.bot.food===food,'blackout changed health or food');
        check(A.chatSince(t).some(line => /things are in one of the chests/.test(line)), 'blackout did not announce lost inventory');
    } finally {
        await cue('cue end');
        await S.cmd('gamerule naturalRegeneration true');
        await cue('danger lethal');
    }
    return 'Health and food stayed constant during the active encounter and at timeout. The blackout still made chests.';
});

// Start at a particular dawn in the disposable bot world. Only edit SavedData with the server stopped.
// The production commands, inventory, book packets, counter, and sleep logic are all exercised live.
const nbt = require('prismarine-nbt');
const zlib = require('zlib');
const savedData = path.join(__dirname, 'server/world/data/understudy.dat');
function alexUuid() {
    // Minecraft's offline-player UUID is UUID.nameUUIDFromBytes("OfflinePlayer:" + name).
    const bytes = require('crypto').createHash('md5').update('OfflinePlayer:Alex').digest();
    bytes[6] = (bytes[6] & 15) | 48;
    bytes[8] = (bytes[8] & 63) | 128;
    const hex = bytes.toString('hex');
    return [hex.slice(0,8),hex.slice(8,12),hex.slice(12,16),hex.slice(16,20),hex.slice(20)].join('-');
}
async function duesFixture(ledger, extra = {}) {
    await S.cmd('gamerule doDaylightCycle false');
    await S.cmd('time set 1000');
    const id = alexUuid();
    A.quit(); B.quit();
    await S.stop();
    const root = (await nbt.parse(fs.readFileSync(savedData))).parsed;
    const world = root.value.data.value;
    world.season.value.storyStart = nbt.long(0n);
    world.season.value.playTicks = nbt.long(26n * 1200n);
    world.intensity = nbt.string('standard');
    delete world.lastBedScareNight;
    world.dues = nbt.comp({
        enabled: nbt.byte(1), betrayal: nbt.byte(0), dawn: nbt.long(10n), worldDay: nbt.long(0n),
        players: nbt.comp({ [id]: nbt.comp({ ledger: nbt.string(JSON.stringify(ledger)), history: nbt.list(nbt.string([])) }) }),
        victims: nbt.comp({}),
        ...(extra.placed ? { placed: nbt.list(nbt.string(extra.placed)) } : {})
    });
    if (extra.danger) world.danger = nbt.string(extra.danger);
    fs.writeFileSync(savedData,zlib.gzipSync(nbt.writeUncompressed(root)));
    S = new Server(JAR);
    await S.start(false);
    A = new Bot('Alex'); B = new Bot('Sam');
    await A.join(); await B.join();
    await S.cmd('time set 1000');
    await S.cmd('gamerule doDaylightCycle false');
    if (!extra.danger) await S.cmd('understudy danger off');
    await S.cmd('clear Alex');
    // Dues never strikes a badly hurt player, and an earlier test may have left Alex hurt.
    await S.cmd('effect give Alex minecraft:instant_health 1 10 true');
    await S.cmd('effect give Alex minecraft:saturation 1 10 true');
}
function readSaved() {
    return nbt.simplify(nbt.parseUncompressed(zlib.gunzipSync(fs.readFileSync(savedData))));
}
async function savedLedger() {
    await S.cmd('save-all flush', 1100);
    const root = nbt.simplify((await nbt.parse(fs.readFileSync(savedData))).parsed);
    return JSON.parse(root.data.dues.players[alexUuid()].ledger);
}
function unpackPos(value) {
    const packed = BigInt(value);
    return new Vec3(Number(BigInt.asIntN(26, packed >> 38n)), Number(BigInt.asIntN(12, packed)),
        Number(BigInt.asIntN(26, packed >> 12n)));
}
test('v08:dues-task (private note, one reroll, and earned late credit)', async () => {
    await duesFixture({});
    const t = A.mark();
    check(/issued/.test(await cue('cue dues Alex')), 'cue failed');
    const first = await cue('dues Alex');
    await A.say('/understudy dues reroll');
    const next = await cue('dues Alex');
    check(first !== next && A.since(t,'open_book').length >= 2, 'missing or repeated private book');
    await A.say('/understudy dues reroll');
    check(A.chatSince(t).some(s => s.includes('No reroll')), 'second reroll succeeded');
    check(!B.since(t,'open_book').length && !B.chatSince(t).some(s => /torn note|Debt [0-9]/i.test(s)), 'Sam received a task or debt');
    const task = { action:'mine', target:'minecraft:dirt', label:'Mine {n} dirt', dimension:'minecraft:overworld',
        place:0, amount:2, twist:'ANY' };
    await duesFixture({task, debt:40, late:true, issued:9});
    await tp(A,40.5,-60,40.5);
    await S.cmd('give Alex dirt 2');
    check(/0\/2/.test(await cue('dues Alex')), 'a gift counted as mined dirt');
    for (const x of [41,42]) {
        await S.cmd(`setblock ${x} -60 40 dirt`);
        await A.bot.dig(A.bot.blockAt(new Vec3(x,-60,40)));
    }
    await sleep(350);
    const paid = await cue('dues Alex');
    check(/No open task.*Debt 25\//.test(paid),'late completion: '+paid);
    return 'Only Alex received the book; one reroll; two mined dirt paid 15 debt.';
});
test('v08:dues-consequence (private notice and intact lost property)', async () => {
    await duesFixture({debt:78});
    await tp(A,500.5,-60,0.5);
    await S.cmd('setblock 501 -60 0 chest');
    await S.cmd('give Alex diamond_pickaxe[minecraft:damage=17,minecraft:custom_name=\'{"text":"Alex pick"}\']');
    const t = A.mark();
    for (let i=0;i<20 && !A.chatSince(t).some(s => /Lost property took/.test(s));i++) {
        const chest = await A.bot.openContainer(A.bot.blockAt(new Vec3(501,-60,0)));
        chest.close(); await sleep(200);
    }
    check(A.chatSince(t).some(s => /Lost property took/.test(s)), 'no consequence landed');
    check(!B.chatSince(t).some(s => /Lost property took/.test(s)), 'notice was public');
    const l = await savedLedger(), at = unpackPos(l.chest);
    const distance = Math.hypot(at.x-500,at.z);
    check(distance>=150 && distance<=300 && !itemCount(A,'diamond_pickaxe'), 'distance or inventory incorrect');
    await tp(A,at.x+0.5,-60,at.z+0.5);
    const contents = await S.cmd(`data get block ${at.x} ${at.y} ${at.z} Items`);
    check(/diamond_pickaxe/.test(contents) && /Alex pick/.test(contents) && /17/.test(contents), 'damaged named item missing: '+contents);
    // Load a second valid section of the ring. A relocation never needs to open an unloaded destination.
    await S.cmd('forceload add 663 -64 722 64',1700);
    await S.cmd('time set 24001',1400);
    await S.cmd('time set 48001',1400);
    const relocated = await savedLedger();
    check(relocated.chest!==l.chest,'untouched chest did not move after two dawns');
    const next = unpackPos(relocated.chest);
    await S.cmd('time set 1000');
    A.quit(); B.quit();
    await S.stop();
    S = new Server(JAR);
    await S.start(false);
    A = new Bot('Alex'); B = new Bot('Sam');
    await A.join(); await B.join();
    await tp(A,next.x+0.5,-60,next.z+0.5);
    const recovered = await S.cmd(`data get block ${next.x} ${next.y} ${next.z} Items`);
    check(/diamond_pickaxe/.test(recovered) && /Alex pick/.test(recovered) && /17/.test(recovered),
        'relocated chest lost the pick after restarting: '+recovered);
    check((await savedLedger()).chest===relocated.chest,'restart lost the current clue');
    await S.cmd('forceload remove 663 -64 722 64');
    return 'Named pick first placed '+distance.toFixed(0)+' blocks away, relocated after two dawns, and still had its name and damage after restart.';
});
test('v08:dues-night (Sam alone skips at 100% after Alex loses a bed and Dues is paused)', async () => {
    await duesFixture({debt:78});
    await tp(A,500.5,-60,0.5); await tp(B,5.5,-60,24.5);
    await S.cmd('give Alex red_bed');
    await S.cmd('setblock 501 -60 0 chest');
    for (let i=0;i<20 && itemCount(A,'red_bed');i++) {
        const chest = await A.bot.openContainer(A.bot.blockAt(new Vec3(501,-60,0)));
        chest.close(); await sleep(200);
    }
    check(!itemCount(A,'red_bed') && (await savedLedger()).bed, 'bed was not put in lost property');
    await cue('dues off');
    await S.cmd('gamerule playersSleepingPercentage 100');
    await S.cmd('time set 13500');
    await S.cmd('gamerule doDaylightCycle true');
    await sleep(5700);
    check(B.bot.time.timeOfDay>12000, 'skipped with no actual sleeper');
    for (let attempt=0;attempt<3 && B.bot.time.timeOfDay>12000;attempt++) {
        try { await B.bot.sleep(B.bot.blockAt(BASE.bedHead)); } catch (e) { /* one occupied attempt can be refused */ }
        await sleep(6000);
    }
    check(B.bot.time.timeOfDay<12000 && !A.bot.isSleeping, 'Sam sleeping alone did not advance the day');
    return '100% gamerule, two online players, one actual sleeper; daylight advanced.';
});

test('qa:custody-crash (server killed mid-move: the named pick comes back)', async () => {
    await duesFixture({debt:78});
    await tp(A,500.5,-60,0.5);
    await S.cmd('setblock 501 -60 0 chest');
    await S.cmd('give Alex diamond_pickaxe[minecraft:damage=23,minecraft:custom_name=\'{"text":"Crash pick"}\']');
    await sleep(400);
    const t = A.mark();
    for (let i=0;i<20 && !A.chatSince(t).some(s => /Lost property took/.test(s));i++) {
        const chest = await A.bot.openContainer(A.bot.blockAt(new Vec3(501,-60,0)));
        chest.close(); await sleep(200);
    }
    check(A.chatSince(t).some(s => /Lost property took/.test(s)), 'no lost-property take landed');
    // No save-all: the only thing on disk is what the mod wrote before moving the pick.
    const records = readSaved().data.custody || [];
    const rec = records.find(r => r.kind === 'lost-property');
    const json = v => JSON.stringify(v, (k, x) => typeof x === 'bigint' ? x.toString() : x);
    check(rec && /Crash pick/.test(json(rec.items)), 'no custody record on disk before the move: '+json(records));
    const at = unpackPos(rec.dest);
    // Keep the chest's chunk in memory so it can't be written before the crash: the worst case.
    await S.cmd(`forceload add ${at.x} ${at.z}`, 300);
    A.quit();                    // Alex's player file is saved now, without the pick
    B.quit();
    await sleep(1500);
    S.proc.kill('SIGKILL');
    await S.exited;
    S = new Server(JAR);
    await S.start(false);
    A = new Bot('Alex');
    await A.join();
    B = new Bot('Sam');
    await B.join();
    await sleep(2500);
    const inv = await S.cmd('data get entity Alex Inventory');
    await tp(A, at.x+0.5, -59, at.z+0.5);
    await sleep(800);
    const chest = await S.cmd(`data get block ${at.x} ${at.y} ${at.z} Items`);
    const inChest = /Crash pick/.test(chest), onAlex = /Crash pick/.test(inv) && /23/.test(inv);
    check(inChest || onAlex, 'the pick is gone after the crash. inventory: '+inv+' chest: '+chest);
    const left = (readSaved().data.custody || []).filter(r => r.kind === 'lost-property');
    await S.cmd('forceload remove all');
    return onAlex && !inChest ? 'The chest chunk never reached disk; on rejoin the named, damaged pick was given back to Alex.'
        : inChest && !onAlex ? 'The chest reached disk with the pick; nothing to give back (no duplicate).'
        : 'The pick is both in the chest and on Alex (a duplicate, by design).'
        + (left.length ? ' Records left: '+left.length : '');
});
// Mineflayer can't decode potion items in a brewing stand's window, so open it and shift-click with raw packets.
async function shiftTakeFromStand(bot, pos, slots) {
    const t = bot.mark();
    await bot.bot.lookAt(pos.offset(0.5, 0.5, 0.5));
    bot.bot.activateBlock(bot.bot.blockAt(pos)).catch(() => {});
    check(await bot.waitUntil(() => bot.since(t, 'open_window').length > 0, 5000), 'the stand never opened');
    const windowId = bot.since(t, 'open_window')[0].data.windowId;
    await sleep(300);
    for (const slot of slots) {
        bot.bot._client.write('window_click', { windowId, stateId: 0, slot, mouseButton: 0, mode: 1, changedSlots: [],
            cursorItem: { itemCount: 0 } });
        await sleep(250);
    }
    bot.bot._client.write('close_window', { windowId });
    await sleep(300);
}
test('qa:brew-provenance (a gifted potion taken from a stand does not count)', async () => {
    const task = { action:'brew', target:'minecraft:awkward', label:'Brew {n} awkward potion', dimension:'minecraft:overworld',
        place:0, amount:2, twist:'ANY' };
    await duesFixture({task, issued:10});
    await tp(A,600.5,-60,0.5);
    const potion = p => `{id:"minecraft:potion",count:1,components:{"minecraft:potion_contents":{potion:"minecraft:${p}"}}}`;
    // A finished potion put into a stand from outside: vanilla's "brewed" trigger fires when it's taken out.
    const placed = await S.cmd(`setblock 602 -60 0 brewing_stand{Items:[${potion('awkward').replace('{','{Slot:0b,')}]}`);
    check(/Changed the block/.test(placed), 'could not place the stand: '+placed);
    await shiftTakeFromStand(A, new Vec3(602,-60,0), [0]);
    const took = await S.cmd('data get entity Alex Inventory');
    check(/awkward/.test(took), 'could not take the potion out of the stand: '+took);
    const before = await cue('dues Alex');
    check(/0\/2/.test(before), 'a potion that was never brewed counted: '+before);
    // A real brew with Alex at the stand.
    await S.cmd(`setblock 604 -60 0 brewing_stand{Items:[${potion('water').replace('{','{Slot:0b,')},${potion('water').replace('{','{Slot:1b,')},{Slot:3b,id:"minecraft:nether_wart",count:1},{Slot:4b,id:"minecraft:blaze_powder",count:1}]}`);
    await tp(A,603.5,-60,0.5);
    await S.cmd('tick sprint 420', 2500);
    let brewed = '';
    for (let i=0;i<20 && !/awkward/.test(brewed);i++) { await sleep(500); brewed = await S.cmd('data get block 604 -60 0 Items[0]',200); }
    check(/awkward/.test(brewed), 'the stand never finished brewing: '+brewed);
    await shiftTakeFromStand(A, new Vec3(604,-60,0), [0, 1]);
    const after = await cue('dues Alex');
    check(/No open task/.test(after), 'two brewed potions did not finish the task: '+after);
    return 'The gifted awkward potion left progress at 0/2; two awkward potions brewed with Alex at the stand paid the task.';
});
test('qa:danger-off-reverts (Dues lava and magma turn back; a player\'s lava stays)', async () => {
    // BlockPos.asLong is signed: rebuild it as a signed 64-bit value.
    const posLong = (x,y,z) => BigInt.asIntN(64, ((BigInt(x) & 0x3FFFFFFn) << 38n) | ((BigInt(z) & 0x3FFFFFFn) << 12n) | (BigInt(y) & 0xFFFn)).toString();
    await S.cmd('setblock 700 -61 0 lava');
    await S.cmd('setblock 702 -61 0 magma_block');
    await S.cmd('setblock 704 -61 0 lava');
    await duesFixture({}, { danger:'lethal', placed:[
        `minecraft:overworld|${posLong(700,-61,0)}|lava`, `minecraft:overworld|${posLong(702,-61,0)}|magma`] });
    await tp(A,702.5,-60,3.5);
    await sleep(1000);
    check(/passed/i.test(await S.cmd('execute if block 700 -61 0 lava')), 'fixture lava missing (danger was already off?)');
    await cue('danger off', 300);
    await sleep(5600);
    const water = await S.cmd('execute if block 700 -61 0 water');
    const dirt = await S.cmd('execute if block 702 -61 0 dirt');
    const kept = await S.cmd('execute if block 704 -61 0 lava');
    await cue('danger lethal');
    await S.cmd('effect clear Alex');
    for (const x of [700,702,704]) await S.cmd(`setblock ${x} -61 0 grass_block`);
    check(/passed/i.test(water), 'Dues lava was not turned back into water: '+water);
    check(/passed/i.test(dirt), 'Dues magma was not turned back into dirt: '+dirt);
    check(/passed/i.test(kept), 'a player\'s lava was touched: '+kept);
    return 'Danger off turned Dues lava into water and magma into dirt, and left a player\'s lava alone.';
});
test('qa:kill-switch (restore private lights and cancel a queued collapse)', async () => {
    await cue('cue end');
    await cue('danger hurts');
    await S.cmd('time set 1000');
    await S.cmd('fill 392 -51 -6 408 -50 6 stone');
    await tp(A,400.5,-49,0.5);
    await tp(B,404.5,-49,2.5);
    const view = A.mark();
    const out = await cue('cue trap Alex lightsout');
    check(/lights around Alex are going out/i.test(out), 'could not cue lights out: '+out);
    const dark = await A.waitUntil(() => A.blocksSince(view).find(b => b.name==='air' && b.pos.y===-49),5000);
    check(dark && B.blockAt(dark.pos)==='torch', 'Alex and Sam did not see different torch states');
    await cue('enabled false');
    check(await A.waitUntil(() => A.blockAt(dark.pos)==='torch',3000), 'disabled world left a fake dark torch');
    const disabled = await cue('cue trap Alex lightsout');
    check(/disabled/.test(disabled), 'disabled world accepted a trap: '+disabled);
    await cue('enabled true');
    await tp(A,398.5,-49,0.5);
    await S.cmd('gamemode creative Alex');
    check(/survival player/.test(await cue('cue trap Alex collapse')), 'creative player was eligible for a trap');
    await S.cmd('gamemode survival Alex');
    // Queue both console commands together, before the collapse's 16-tick wind-up can finish.
    const queued = await S.cmd('understudy cue trap Alex collapse\nunderstudy enabled false',1200);
    await cue('enabled true');
    check(/floor under Alex is cracking/i.test(queued), 'collapse was not queued: '+queued);
    check(await execIf('block 398 -50 0 minecraft:stone'), 'floor broke after disabling the mod');
    return 'Only Alex saw the dark torch. Disabling restored it immediately and left the queued floor intact.';
});

test('qa:sleep-percentages (four players use vanilla 0, 50 and 100 percent thresholds)', async () => {
    await duesFixture({});
    // Disable surprises while measuring vanilla counting. This case uses four connected survival players.
    await cue('enabled false');
    const extra = [new Bot('Jordan'),new Bot('Taylor')];
    try {
        for (const bot of extra) await bot.join();
        const group = [A,B,...extra];
        for (let i=0;i<group.length;i++) {
            const x = 8+i*3;
            await S.cmd(`setblock ${x} -60 25 red_bed[facing=south,part=foot]`);
            await S.cmd(`setblock ${x} -60 26 red_bed[facing=south,part=head]`);
            await tp(group[i],x+0.5,-60,24);
        }
        async function bed(bot,i) {
            await bot.bot.sleep(bot.bot.blockAt(new Vec3(8+i*3,-60,26)));
        }
        for (const [percentage,n] of [[0,1],[50,2],[100,4]]) {
            await S.cmd(`gamerule playersSleepingPercentage ${percentage}`);
            await S.cmd('time set 14000');
            await S.cmd('gamerule doDaylightCycle true');
            for (let i=0;i<n-1;i++) await bed(group[i],i);
            await sleep(5600);
            check(A.bot.time.timeOfDay>12000,`${percentage}% skipped with only ${n-1} sleepers`);
            await bed(group[n-1],n-1);
            check(await A.waitUntil(() => A.bot.time.timeOfDay<12000,9000),`${percentage}% failed to skip with ${n} sleepers`);
            await S.cmd('gamerule doDaylightCycle false');
        }
    } finally {
        for (const bot of extra) bot.quit();
        await S.cmd('gamerule doDaylightCycle false');
        await S.cmd('gamerule playersSleepingPercentage 100');
        await cue('enabled true');
    }
    return 'With four players, one, two and four sleepers were required at 0%, 50% and 100%.';
});

test('qa:dawn (partial credit once and forget removes the ledger)', async () => {
    const task = {action:'mine', target:'minecraft:dirt', label:'Mine {n} dirt',
        dimension:'minecraft:overworld',place:0,amount:4,twist:'ANY'};
    await duesFixture({task,progress:2,debt:40,issued:10});
    await S.cmd('time set 24001',1300);
    let ledger = await savedLedger();
    check(ledger.late && ledger.debt===47.5,'partial credit: '+JSON.stringify(ledger));
    await S.cmd('time set 1000',1300);
    await S.cmd('time set 24001',1300);
    ledger = await savedLedger();
    check(ledger.task && ledger.debt===47.5,'replaying dawn charged or replaced the task');
    await S.cmd('kill Alex',1200);
    check(await A.waitUntil(() => A.bot.health>0,7000),'Alex never respawned');
    ledger = await savedLedger();
    check(ledger.task && ledger.debt===47.5,'dying changed the task or debt');
    const mark = B.mark();
    await B.say('/understudy dues Alex');
    check(!B.chatSince(mark).some(s => s.includes('Mine 4 dirt')), 'non-op read Alex’s note');
    await A.say('/understudy forget me');
    check(/No open task.*Debt 0/.test(await cue('dues Alex')), 'forget kept debt or task');
    return 'Half progress charged 7.5 once, debt survived death, a non-op could not read the note, and forget cleared the ledger.';
});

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
