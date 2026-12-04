// Manual render check: starts the test server, joins a bot (Sam), waits for a real client named Dev, then cues
// scenes that draw the Understudy so the client's screen can be checked. Run it, then start a dev client with --username Dev --quickPlayMultiplayer 127.0.0.1:25599 and watch.
'use strict';
const { Server, Bot, sleep } = require('./lib');

const JAR = process.argv[2];
// Watch the client window: each step logs what should be on screen now.
const shot = name => console.log('on screen now: ' + name);
const face = 'execute as Dev at Dev run tp Dev ~ ~ ~ facing entity @e[type=understudy:understudy,sort=nearest,limit=1] eyes';

(async () => {
    const S = new Server(JAR);
    await S.start();
    console.log('server up');
    const sam = new Bot('Sam');
    await sam.join();
    await sam.say('/understudy consent all');
    console.log('waiting for Dev');
    await S.waitFor(/Dev joined the game/, 900000);
    await sleep(8000);
    for (const c of ['op Dev', 'gamemode survival Dev', 'time set 6000', 'gamerule advance_time false',
        'gamerule advance_weather false', 'execute as Dev run understudy consent all', 'tp Sam Dev']) console.log(await S.cmd(c));
    await sleep(3000);
    const from = S.lines.length;

    console.log(await S.cmd('understudy cue scene Dev Sam watch', 1500));
    await sleep(1500); await S.cmd(face, 1500); shot('1-watch');
    await sleep(8000);

    console.log(await S.cmd('understudy cue haunt Dev mirror', 1500));
    await sleep(1500); await S.cmd(face, 1500); shot('2-mirror');
    await sleep(8000);

    console.log(await S.cmd('understudy cue haunt Dev behind-you', 1500));
    await sleep(1000); await S.cmd(face, 1000); shot('3-behind');
    await sleep(8000);

    console.log(await S.cmd('time set 18000'));
    console.log(await S.cmd('understudy cue unmasking', 3000));
    for (let i = 0; i < 4; i++) { await sleep(6000); await S.cmd(face, 800); shot('4-unmasking-' + i); }

    console.log('server errors:\n' + S.errorsSince(from).join('\n'));
    sam.quit();
    await S.stop();
    console.log('done');
    process.exit(0);
})().catch(e => { console.error(e); process.exit(1); });
