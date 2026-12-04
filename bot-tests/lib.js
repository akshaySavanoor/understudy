// Bot test harness: runs a real Fabric server with the freshly built mod and connects mineflayer bots to it.
// Bots are real (offline-mode) players to the server. Each one records the packets it receives, so tests can
// check exactly what a player would have seen and heard - and that the other player got none of it.
'use strict';
const { spawn } = require('child_process');
const fs = require('fs');
const path = require('path');
const mineflayer = require('mineflayer');
const { Vec3 } = require('vec3');

const ROOT = __dirname;
const SERVER = path.join(ROOT, 'server');
const JAVA = path.join(ROOT, '..', '..', '.tools', 'jdk-25.0.5.1+2', 'Contents', 'Home', 'bin', 'java');
const PORT = Number(process.env.UNDERSTUDY_BOT_PORT || 25599);
// 26.1.2 speaks the same protocol as 26.1 (775), which is the newest the bot library knows.
const VERSION = '26.1';
const mcData = require('minecraft-data')(VERSION);

const sleep = ms => new Promise(r => setTimeout(r, ms));

// Packets that only matter as noise (movement, chunks, time) are not kept.
const IGNORED = new Set(['rel_entity_move', 'entity_move_look', 'entity_look', 'entity_head_rotation', 'entity_velocity',
    'entity_teleport', 'sync_entity_position', 'update_time', 'keep_alive', 'map_chunk', 'update_light', 'unload_chunk',
    'chunk_batch_start', 'chunk_batch_finished', 'update_view_position', 'ping', 'bundle_delimiter', 'entity_update_attributes',
    'tab_complete', 'declare_commands', 'declare_recipes', 'tags', 'unlock_recipes', 'advancements', 'statistics',
    'chunk_biomes', 'set_ticking_state', 'step_tick', 'damage_event', 'update_health', 'experience']);

class Server {
    constructor(jar) {
        this.jar = jar;
        this.lines = [];
        this.waiters = [];
    }

    prepare() {
        fs.rmSync(path.join(SERVER, 'world'), { recursive: true, force: true });
        fs.rmSync(path.join(SERVER, 'logs'), { recursive: true, force: true });
        for (const f of fs.readdirSync(path.join(SERVER, 'mods'))) {
            if (f.startsWith('understudy-')) fs.rmSync(path.join(SERVER, 'mods', f));
        }
        fs.copyFileSync(this.jar, path.join(SERVER, 'mods', 'understudy-under-test.jar'));
        fs.writeFileSync(path.join(SERVER, 'eula.txt'), 'eula=true\n');
        fs.writeFileSync(path.join(SERVER, 'ops.json'), '[]');
        fs.writeFileSync(path.join(SERVER, 'server.properties'), [
            'online-mode=false', 'server-ip=127.0.0.1', `server-port=${PORT}`, 'level-type=minecraft\\:flat', 'generate-structures=false',
            'generator-settings='+JSON.stringify({biome:'minecraft:plains',layers:[
                {block:'minecraft:bedrock',height:1},{block:'minecraft:dirt',height:2},{block:'minecraft:grass_block',height:1}
            ],structure_overrides:[]}),
            'spawn-protection=0', 'view-distance=6', 'simulation-distance=6', 'difficulty=easy', 'spawn-monsters=false',
            'spawn-animals=false', 'spawn-npcs=false', 'enforce-secure-profile=false', 'max-players=8', 'level-seed=1',
            'motd=Understudy bot tests', 'sync-chunk-writes=false', 'enable-command-block=false',
        ].join('\n') + '\n');
    }

    async start(freshWorld = true) {
        if (freshWorld) this.prepare();
        this.proc = spawn(JAVA, ['-Xmx2G', '-Dunderstudy.vanillaBots=true', '-jar', 'fabric-server-launch.jar', 'nogui'], { cwd: SERVER });
        let buf = '';
        const onData = d => {
            buf += d.toString();
            let i;
            while ((i = buf.indexOf('\n')) >= 0) {
                const line = buf.slice(0, i).replace(/\r$/, '');
                buf = buf.slice(i + 1);
                this.lines.push(line);
                if (process.env.VERBOSE) console.log('  [server] ' + line);
                for (const w of [...this.waiters]) if (w.re.test(line)) { this.waiters.splice(this.waiters.indexOf(w), 1); w.resolve(line); }
            }
        };
        this.proc.stdout.on('data', onData);
        this.proc.stderr.on('data', onData);
        this.exited = new Promise(r => this.proc.on('exit', r));
        await Promise.race([
            this.waitFor(/Done \(/, 240000),
            this.exited.then(code => { throw new Error('server exited before startup, status '+code); })
        ]);
    }

    waitFor(re, ms = 10000) {
        return new Promise((resolve, reject) => {
            const w = { re, resolve };
            this.waiters.push(w);
            setTimeout(() => {
                const i = this.waiters.indexOf(w);
                if (i >= 0) { this.waiters.splice(i, 1); reject(new Error('server never printed ' + re)); }
            }, ms);
        });
    }

    /** Runs a console command; returns the server log lines printed in the next {@code ms} ms. */
    async cmd(command, ms = 400) {
        const from = this.lines.length;
        this.proc.stdin.write(command + '\n');
        await sleep(ms);
        return this.lines.slice(from).map(l => l.replace(/^\[[^\]]*\] \[[^\]]*\]: /, '')).join('\n');
    }

    errorsSince(from) {
        return this.lines.slice(from).filter(l => /\/(ERROR|WARN)\]|Exception|at dev\.understudy/.test(l)
            && !/Can't keep up|moved too quickly|moved wrongly|Mismatch in destroy block pos|voicechat|Voice chat/i.test(l));
    }

    async stop() {
        if (!this.proc) return;
        this.proc.stdin.write('stop\n');
        await Promise.race([this.exited, sleep(30000)]);
        if (this.proc.exitCode === null && this.proc.signalCode === null) {
            this.proc.kill('SIGKILL');
            await this.exited;
        }
    }
}

class Bot {
    constructor(name) {
        this.name = name;
        this.packets = [];
        this.chat = [];
    }

    async join() {
        this.bot = mineflayer.createBot({ host: '127.0.0.1', port: PORT, username: this.name, version: VERSION, auth: 'offline',
            hideErrors: false, checkTimeoutInterval: 120000 });
        this.bot._client.on('packet', (data, meta) => {
            if (IGNORED.has(meta.name)) return;
            this.packets.push({ t: Date.now(), name: meta.name, data });
        });
        this.bot.on('message', msg => this.chat.push({ t: Date.now(), text: msg.toString() }));
        this.bot.on('kicked', r => console.log(`  ! ${this.name} kicked: ${JSON.stringify(r)}`));
        this.bot.on('error', e => console.log(`  ! ${this.name} error: ${e.message}`));
        await new Promise((resolve, reject) => {
            this.bot.once('spawn', resolve);
            this.bot.once('end', r => reject(new Error(this.name + ' disconnected: ' + r)));
        });
        await sleep(1500);
    }

    mark() { return Date.now(); }

    since(t, name) {
        return this.packets.filter(p => p.t >= t && (!name || (name instanceof RegExp ? name.test(p.name) : p.name === name)));
    }

    chatSince(t) { return this.chat.filter(c => c.t >= t).map(c => c.text); }

    /** Block changes received since t, as {pos, name}. Includes section (multi-block) updates. */
    blocksSince(t) {
        const out = [];
        for (const p of this.since(t)) {
            if (p.name === 'block_change') {
                out.push({ t: p.t, pos: new Vec3(p.data.location.x, p.data.location.y, p.data.location.z), name: blockName(p.data.type) });
            } else if (p.name === 'multi_block_change') {
                const c = p.data.chunkCoordinates;
                for (const rec of p.data.records) {
                    // 1.20+ record: stateId << 12 | x << 8 | z << 4 | y
                    const v = BigInt(rec);
                    const state = Number(v >> 12n);
                    const x = Number((v >> 8n) & 15n), z = Number((v >> 4n) & 15n), y = Number(v & 15n);
                    out.push({ t: p.t, pos: new Vec3(c.x * 16 + x, c.y * 16 + y, c.z * 16 + z), name: blockName(state) });
                }
            }
        }
        return out;
    }

    /** Sound names received since t (positional and entity sounds). */
    soundsSince(t) {
        return this.since(t, /^(sound_effect|entity_sound_effect)$/).map(p => soundName(p.data));
    }

    async waitUntil(pred, ms = 10000, step = 100) {
        const end = Date.now() + ms;
        while (Date.now() < end) {
            const v = pred();
            if (v) return v;
            await sleep(step);
        }
        return pred();
    }

    async say(text) {
        this.bot.chat(text);
        await sleep(700);
    }

    look(yawDeg, pitchDeg = 0) {
        // mineflayer: yaw 0 = facing north (-Z), increasing counter-clockwise. Minecraft: 0 = south (+Z), clockwise.
        return this.bot.look(Math.PI - yawDeg * Math.PI / 180, -pitchDeg * Math.PI / 180, true);
    }

    lookAt(pos) { return this.bot.lookAt(pos, true); }

    blockAt(pos) { const b = this.bot.blockAt(pos); return b ? b.name : null; }

    quit() { try { this.bot.quit(); } catch (e) { /* already gone */ } }
}

function blockName(stateId) {
    const b = mcData.blocksByStateId[stateId];
    return b ? b.name : 'state#' + stateId;
}

function soundName(d) {
    const s = d.sound ?? d.soundEvent ?? d.soundId;
    if (s && typeof s === 'object') {
        if (typeof s.soundId === 'number' && s.soundId > 0) {
            // ID-or-inline holder: registry id + 1 on the wire; mineflayer hands back registry id + 1 - 1 + 1... checked
            // against known sounds (grass step), the registry name is at index soundId + 1.
            const e = mcData.sounds[s.soundId + 1];
            return e ? e.name : 'sound#' + s.soundId;
        }
        return s.soundName || s.resource || JSON.stringify(s);
    }
    if (typeof s === 'number') {
        const e = mcData.soundsArray ? mcData.soundsArray.find(x => x.id === s - 1) || mcData.sounds[s] : null;
        return e ? e.name : 'sound#' + s;
    }
    if (typeof d.soundId === 'number') {
        const e = mcData.sounds[d.soundId];
        return e ? e.name : 'sound#' + d.soundId;
    }
    return String(s);
}

module.exports = { Server, Bot, Vec3, sleep, mcData, blockName };
