# Bot tests

End-to-end tests with real players, no game client needed. `run.js` starts a real Fabric server with the freshly built
mod, builds a test cave and base with commands, and connects two [mineflayer](https://github.com/PrismarineJS/mineflayer)
bots: **Alex** (the target) and **Sam** (the friend). It cues every scare and checks what each bot actually received:
block changes, sounds, bodies, chat, titles, items. Sam must receive nothing private.

What it can't judge: how things look and feel on screen, and Simple Voice Chat audio (bots have no voice client).

## Setup (once)

```
cd bot-tests
npm install
# server/ needs a Fabric 26.1.2 server (Java 25): fabric-server-launch.jar, .fabric/, libraries/, versions/, config/,
# and mods/ with fabric-api and (optionally) voicechat. The understudy jar is copied in on every run.
```

## Run

```
../gradlew build                    # or the offline gradle
node run.js                         # everything (~15 min, the director test alone is ~4 min)
node run.js "trap:ore,bed:"         # only tests whose names contain these
VERBOSE=1 node run.js evidence      # also print the server log
```

Results: console, `out/results.json`, `out/server.log`. A fresh world is generated every run (flat, seed 1).
Uses ports 25599 (game) and 24499 (voice).
