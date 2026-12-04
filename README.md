# Understudy

**A Minecraft horror mod that learns your friends, plays them while they're away, and then comes for you.**

Minecraft Java **1.21.1** · **Fabric** · optional **Simple Voice Chat** · version 0.7.0 (alpha)

> You log in to your shared base. *"Sam joined the game."* Sam walks to the farm the way Sam always does,
> types "ok da" the way Sam always types, adds a few planks to the wall, and logs off.
> Later the real Sam logs in.
> "Thanks for finishing the wall." – "…I wasn't even on."
>
> That night, alone in the mine, you get a message from Sam: *"vaa inga, diamonds"*. Sam is on Discord,
> at home. You go anyway.

---

## Contents

1. [How it works](#1-how-it-works)
2. [Requirements](#2-requirements)
3. [Install (every player)](#3-install-every-player)
4. [Host a server](#4-host-a-server)
5. [Test it alone (solo)](#5-test-it-alone-solo)
6. [Test it with friends](#6-test-it-with-friends)
7. [Commands](#7-commands)
8. [Intensity, danger and timing](#8-intensity-danger-and-timing)
9. [Voice and languages](#9-voice-and-languages)
10. [Privacy and your data](#10-privacy-and-your-data)
11. [Troubleshooting](#11-troubleshooting)
12. [For developers](#12-for-developers)
13. [Roadmap](#13-roadmap)

---

## 1. How it works

In theatre, an **understudy** learns an actor's part by watching them, then performs it when the actor is
absent. This mod does that to your friend group. Then it stops performing and starts hunting.

### Consent first: the "audition"
On first join every player gets a chat prompt:

| Button | Meaning |
|---|---|
| **[Join the cast]** | It may learn your chat style and your habits |
| **[Habits only]** | It may look and move like you, but **never speaks as you** |
| **[Allow voice]** | A separate opt-in: it may keep short clips of your voice (needs Simple Voice Chat) |
| **[Decline]** | It never learns from you and never plays you |

Nothing is recorded until a player says yes. `/understudy forget me` deletes everything at any time.
(Traps and the hunt are part of the world, so they can happen to anyone playing on it.)

### What it learns

| What | How |
|---|---|
| **How you type** | It stores your **public** chat lines and later recombines **your own words**, copying your habits (all lowercase, no full stops). It doesn't know any language, so Kannada, Hindi, Hinglish, `wru`, `ok da` all work. |
| **How you call people** | When you send a message and a friend who was 16+ blocks away walks to that spot within a minute, that line is remembered as one of your "come here" lines. It never reads the words, so it works in any language. |
| **Where you go** | Every 2 seconds it notes where you're standing, which gives it your favourite spots and routes. |
| **What you build with** | The blocks you actually place, and where you were building. |
| **Your voice** (optional) | Up to 16 short clips (0.5–4 s) of normal proximity voice. Group calls and whispers are never kept. |

### The story: stages, rounds and a true ending

Like the popular horror mods, it starts slow and gets worse over in-game days:

| Stage | When (standard intensity) | What can happen |
|---|---|---|
| **Rehearsal** | Days 0–2 of round 1 | Nothing. It only learns. |
| **Performing** | Days 3–4 | Stand-Ins (Act II), private scenes (Act III), small wrong things (knocks, footsteps, a friend "leaving the game"), sleepless nights |
| **Dangerous** | Day 5 on (later rounds: straight away) | Traps, lures, jumpscares, the follower, stolen beds |
| **Finale** | After enough performances | The hunt (Act IV) |

Each finale ends a **round**:
- **You win** (Spotlight it enough times): it retreats, and the next round starts after a short rest, stronger.
- **It wins** (everyone recast): same round again, and it's **angrier**: shorter cooldowns and harder hunts.
  Rage goes up to 3, and every win calms it by 1.
- **Time runs out**: a draw, and the finale comes back soon.
- Win **3 rounds** (`/understudy rounds` changes this) and you get the **true ending, "Closing night"**:
  the last Playbill, and it's **gone for good** on that world. Or turn on `/understudy endless true` and it
  never leaves.

### The tension director: why it never feels random
It doesn't roll dice on a timer. It paces every player like a horror film, separately:

1. **Quiet.** Nothing happens for a while, long enough to relax.
2. **Build.** Two to four small wrong things: a knock on your door, footsteps behind you, a chest opening by
   itself, a whisper, "Sam left the game" while Sam is standing next to you.
3. **Peak.** One real scare: it's behind you, something follows you, the lights die, a lure, a trap.
4. **Silence.** A long rest, so the next one lands.

Under the hood every player has a hidden **dread** level. Being **alone, underground, in the dark or out at
night** raises it; being **with friends, or at home in daylight**, lowers it. High dread makes the build shorter
and the peak come sooner. A group standing together still gets its turn, just later, and with the scares that
work on groups (a friend's face slipping, a whisper only you got).

**It picks what fits where you are.** Knocking only happens at your base at night with a door nearby. Lights
out only where there are torches. Echoes only underground. Traps only when you're alone. It never repeats the
same scare twice in a row on you, and it holds back while you're fighting real monsters or low on health.
Each player's own day is different, so everyone ends up with a different story.

### Act II – Stand-In
While a friend is **offline** and someone else is on the base:
- "**Sam joined the game**", and Sam appears in the **tab list with Sam's real skin**.
- "Sam" walks Sam's usual spots, opens doors and holds Sam's favourite block.
- It types 1–2 lines in Sam's style, and may say a clip in Sam's real voice.
- Ask "sam?" in chat and it may answer (sometimes out loud). When it has nothing to say it types **"line?"**,
  theatre slang for a forgotten line. That's its tell.
- It leaves a few blocks from Sam's palette at Sam's build spot. With danger on it also makes trouble:
  - it may **move a stack or two from another friend's chest into Sam's chest**, so Sam gets blamed (items
    are only ever moved, never deleted);
  - at night it leaves up to two doors open.
- Then "**Sam left the game**". Get within 5 blocks or hit it and it logs off immediately. If the real Sam
  connects mid-performance, the fake logs off first, so it looks like a reconnect.

### Act III – Split Cast
Everyone is online, but **only one player** sees or hears each scene:

| Scene | What one player experiences | What everyone else sees |
|---|---|---|
| **Watch** | "Sam" standing 14–32 blocks away, staring. Once noticed, it walks off and is gone. | Nothing. The body is never sent to them and makes no sound. |
| **Whisper** | A chat line from Sam that only they received | Nothing, including Sam |
| **Evidence** | A block from Sam's palette that exists only on their screen. Click it and it's gone. | Nothing. The real world never changed. |
| **Voice** | Sam's real voice right behind them | Nothing |
| **Flicker** | The **real** Sam, standing right there, turns into the faceless form for a moment | Nothing. Sam can swear on Discord it's them; you saw what you saw. |
| **Mirror** | **You**, standing at one of your usual spots, staring back at you. Then you walk away. | Nothing |

Watch and Voice only run while the real Sam is 96+ blocks away or in another dimension. The music cuts out
right before most scenes.

### Small wrong things (the build-up)
Each happens to **one player only**. The friend next to you heard nothing.

| | What happens |
|---|---|
| **Footsteps** | Four steps walking up behind you, on whatever you're standing on. Turn around: nothing. |
| **Knock** | Three slow knocks on your base's door at night. Sometimes the door then swings open (only for you). |
| **Chest** | A chest in your base opens and closes by itself. |
| **Torch** | The torches in front of you stutter out and come back. |
| **"Left the game"** | "Sam left the game", in your chat only, while Sam never left. A while later, "Sam joined the game". |
| **Rehearsal notes** | A book appears in your inventory: *your* chat lines, the places you stand most (with coordinates), the blocks you build with. "I've been practising you." Once per round. |
| **Hiss** | A creeper hisses right behind you. There's no creeper. (Dangerous stage) |
| **Touch** | You flinch as if something hit you. No damage. (Dangerous stage) |
| **Fake death** | "Sam fell from a high place", in your chat only, while Sam is far away and fine. Sometimes "Sam was slain by *you*". (Dangerous stage) |
| **Fumble** | Two items on your hotbar swap places. Did you scroll? (Dangerous stage, danger on) |
| **Whisper, evidence, voice** | The Act III scenes above. |

### Big scares (the peak)

| | What happens |
|---|---|
| **Behind you** | It stands right behind you, breathing. Turn around and it's in your face: a scream, darkness, gone. Never any damage. If you never turn around, the Playbill tells you how long it stood there. Once per session. |
| **The follower** | It walks **your exact path**, a few seconds behind you, sometimes wearing a far-away friend's face. Look at it and it stops. Look away and it's closer. If it reaches you, you feel it. |
| **Watch, flicker, mirror** | The Act III scenes above. |
| **Lights out, lures, traps** | Below. |

### Nights
Some nights you can't sleep (each player at most once a night; in multiplayer that means nobody skips the night):

| | What happens |
|---|---|
| **Occupied** | Someone is already in your bed, **wearing your face**. Look away and it's gone, but the bed stays "occupied" all night. |
| **Monsters** | "You may not rest now; there are monsters nearby." There aren't. Something knocks on the door. |
| **Wake** | You fall asleep, and wake up a moment later with it standing at the foot of the bed. No more sleep tonight. (Dangerous stage) |
| **Stolen bed** | While you're far from home at night, your bed disappears. It's in a friend's chest (or another chest nearby), and your respawn point is gone until you put it back. The bed is moved, never deleted. (Dangerous stage, danger on) |

### Traps and lures (danger on, "Dangerous" stage)
These only happen to a player who is **alone** (nobody within 48 blocks), so nobody can confirm what they saw,
and who has played on the world for at least an hour (standard).

| | What happens |
|---|---|
| **Lure** | A friend calls you over. It never uses a fixed message. It uses: one of that friend's own learned "come here" lines (never the same one twice on you), **or** their voice from that direction, **plus** the sound of someone mining over there. The spot is always a place that friend really goes. As you get close you see the friend there (only you), crouch-spamming "come here", and walking off out of sight. Then the ambush. |
| **Ambush** | Diamonds in the wall over a hollow floor; or the tunnel behind you sealed, your lights going out, and something running at you that nobody else can see. |
| **Floor collapse** | The natural floor under you cracks for under a second (jump!), then drops into the cave below. |
| **Fake diamonds** | Only you see diamond ore in a cave wall. Step up to mine it and the floor gives way. |
| **Lights out** | The torches around you go out one by one, farthest first, **only on your screen**. Your friend standing next to the same torches sees them lit. |
| **Sealed in** | In a narrow tunnel, the way you came is filled with the tunnel's own stone, behind your back. |
| **Echo** | Underground, your footsteps repeat a beat late, behind you. When you stop, one more step. |

**Rules that keep it fair:**
- It only ever breaks or places **natural** blocks (stone, deepslate, tuff, dirt, netherrack…), never
  anything within 20 blocks of where anyone builds, and never near spawn.
- No lava, no void, no water landings that make it pointless. Falls are 5–14 blocks in round 1.
- **Round 1 traps can't kill** (they stop at one heart). From round 2, or when it's angry, they can, if
  danger is `lethal`.
- At most one dangerous trap per player per play session (3 on creator), with a cooldown between haunts.

### Act IV – the finale ("Recast")
After enough performances (3 / 7 / 12 on creator / standard / subtle), the next Stand-In is the finale:
1. Fake Sam stops pretending and walks straight up to the group. If everyone is online it plays someone who is
   *there*, so the group sees **two Sams**.
2. Get close, Spotlight it, or wait, and it types **"line?"**, drops the costume and becomes its **true form**:
   a blank, faceless, stitched body, slightly too tall.
3. **OFF BOOK.** It turns night, the music stops, and it hunts everyone nearby. Anyone without a Spotlight is
   handed one. You hear a heartbeat when it's close.
   - **Swords do nothing.** Only the **Spotlight** hurts it (5 s recharge during the hunt). Hits needed:
     2 + number of players + (round − 1), up to 6.
   - Every so often it **wears the face of a friend who is right there** and **copies them live**: their
     crouches, their jumps, what they're holding. "I'm the one jumping" on Discord doesn't help.
   - Spotlighting a real friend gives it back a hit.
4. **Caught = recast.** You become a spectator until the hunt ends. **Nobody can read your chat**, and it may
   type *as you*. Your friends hear you on Discord saying you're dead while "you" are still in chat. On
   `hurts` you're caught instead of dying; on `lethal` you die for real (keepInventory is respected).
5. The end: **CURTAIN** (you won), **RECAST** (it won) or **INTERMISSION** (time ran out). Everyone gets the
   **Playbill**: a book of everything it did, including the traps and who it framed. Recast players get their
   game mode back, where they were caught (or at their respawn point if they died).

With danger `off`, the finale is the old ending: a bow and the Curtain.

### The Spotlight (counterplay)
Craft: **spyglass + glowstone dust + paper** (shapeless), or find it in the Tools creative tab. Right-click
it at a suspect up to 32 blocks away. It has a 1-minute cooldown (5 s during the hunt).

| Target | Result |
|---|---|
| **The Understudy** | It's forced into its true form. In a Stand-In it's caught and rests twice as long. In the hunt it's a hit. A lure's runner vanishes. |
| **Your real friend** | They glow for 10 s, you hear distant clapping, and the Understudy comes back sooner (in the hunt it heals a hit). |

### Things your friends will deny
Scares built to survive a Discord call: you saw it, your friend truthfully says it never happened, and you're both right.

| | What happens |
|---|---|
| **Split** | You're standing next to Sam. Sam is also over there on the hill, waving at you. The Sam beside you sees nothing. |
| **Death lie** | Only you read "Sam fell from a high place", and Sam's body is lying over there. Sam is fine. |
| **False advancement** | Only you read "Sam has made the advancement [We Need to Go Deeper]". Sam has never been to the Nether. |
| **Compass** | A compass named "Sam" in your inventory, pointing somewhere nobody goes. Follow it: a sign in Sam's words. |
| **Forgery** | A real sign, or a book signed by Sam in a chest you use, in Sam's own words. Anyone can read it. Sam never wrote it. |

### Cue cards (secret challenges)
Some nights everyone reads the same line: *"Tonight's programme: watch for your cue."* Most nights nothing comes
of it. Some nights (more often as the story darkens) one of you gets a **cue**: a secret challenge that opens on
your screen only, **written from what everyone is doing right now**, so it's never the same list twice:

| Cue | Written when... | To perform it |
|---|---|---|
| **Shadow** | a friend just set off somewhere | stay 8–24 blocks behind them for 60 s; if they look at you from closer than 32, blown |
| **Greeting** | a friend is nearby | crouch at them 4 times within 5 blocks while they watch, then be 24+ blocks away and out of sight within 15 s |
| **Stare** | a friend is in view range | stand still 10–30 blocks away, let them see you for 2 s, then vanish within 10 s |
| **Touch** | a friend is nearby | hit them once from behind, then stay unseen for 20 s |
| **Lure** | you know a place they've never been | get them within 4 blocks of it in 8 minutes, without telling them why |
| **Isolate** | a friend is with others (Performing stage) | get them alone underground (nobody within 48) for 45 s. Then *it* comes for them. |
| **Forgery** | a friend has a favourite block | place 6 of it where another friend often goes, without anyone seeing you place one |

Cues are hard, timed and **checked by the server**. They never break builds, kill anyone or take items.

- **Performed:** "Bravo." Diamonds, ender pearls, a golden apple or a totem (by difficulty), XP, and a favour: the
  Understudy's next big scare passes you by, *or* you choose who it goes after next, *or* it tells you a secret.
  Rewards wait if your inventory is full; they're never dropped.
- **Blown:** "The Understudy takes your part. You're next."
- **Caught:** Spotlight a friend who's mid-cue and you both see **CAUGHT IN THE ACT** (and no applause for it).
- At dawn everyone sees only a count ("Last night: 1 cue performed, 1 blown"). Names go in the Playbill.
- `/understudy cues off` opts you out silently: you still see the same programme line, so nobody can tell.

Once any friend might be acting strange for a reward, "it wasn't me" stops settling anything.

### The show
- **Title cards** at nightfall: "ACT II / Night 4".
- **Previously on Understudy...** when you join: a vague recap and a promise ("Tonight it plays: Jordan"). It keeps it.
- **The laugh after the scream:** after a big scare, sometimes you see yourself take a bow from across the field, with
  applause. Or a friend sees a second you dancing behind your back.
- **Awards** page in the Playbill: most haunted, most impersonated, best performance, missed their cue.
- **Event log** in `world/understudy/events.log`: real time, game day and what happened, for editing the video.

---

## 2. Requirements

| | |
|---|---|
| Minecraft | Java Edition **1.21.1** |
| Loader | **Fabric Loader** 0.16 or newer |
| Required mod | **Fabric API** for 1.21.1 |
| Optional mod | **Simple Voice Chat** for 1.21.1 (voice features only) |
| Where | **Server and every player** need the same mods |
| Players | The scares need **2+ players** for real games; a solo test mode exists (see §5) |
| Skins | Copying real skins needs an **online-mode** server (normal accounts). Offline-mode shows default skins. |
| Hosting | Java **21** to run your own server; Aternos handles that for you |

---

## 3. Install (every player)

1. Download the Fabric installer: <https://fabricmc.net/use/installer/>
2. Run it → **Client** → Minecraft **1.21.1** → **Install**.
3. In the Minecraft Launcher pick the **fabric-loader-1.21.1** profile, press **Play** once, then close the game.
   This creates the `mods` folder.
4. Put these jars in your `mods` folder:
   - `understudy-0.6.0+1.21.1.jar`
   - `fabric-api-…+1.21.1.jar`
   - `voicechat-fabric-1.21.1-….jar` (optional, for voice)

   | System | Mods folder |
   |---|---|
   | Windows | Press **Win+R**, type `%appdata%\.minecraft\mods` |
   | Mac | Finder → Go → Go to Folder → `~/Library/Application Support/minecraft/mods` |
   | Linux | `~/.minecraft/mods` |

5. Start the game with the **fabric-loader-1.21.1** profile. A microphone icon in game means voice chat is
   loaded; the default push-to-talk key is **V**.

If you had an older Understudy jar, delete it first; only one version may be in the folder.

---

## 4. Host a server

### A. Your own computer (testing, or friends on the same Wi-Fi)
Use the **play kit** (`Understudy-Play-Kit.zip`). It contains a ready server folder with all three mods.

1. Install **Java 21**: <https://adoptium.net/temurin/releases/?version=21>. On Windows choose the `.msi` and tick
   "Add to PATH".
2. Open `server/` and double-click **`start-server.bat`** (Windows) or **`start-server.command`** (Mac; the
   first time, right-click → Open).
3. Type `yes` to accept the Minecraft EULA. Wait for `Done (…)! For help, type "help"`.
4. In the server window type:
   ```
   op YourName
   understudy intensity creator
   ```
5. Join: **Multiplayer → Direct Connection**:
   - on the same computer: `localhost`
   - friends on the same Wi-Fi: the host's local IP (Windows `ipconfig` → IPv4 Address)
6. If Windows Firewall asks, click **Allow** (needed for friends and voice).

### B. Aternos (friends anywhere)
Aternos only installs mods that are **published publicly on Modrinth or CurseForge** and that Aternos has
accepted. You can't upload your own jar there.

1. Publish Understudy on Modrinth as **Public** (Unlisted projects don't show up for Aternos).
2. In the Aternos panel go to **Mods** → **"Missing something?"** and suggest
   `https://modrinth.com/mod/understudy`. Aternos reviews it by hand, which takes days to weeks.
3. Once it's listed:
   - Set **Software → Fabric → 1.21.1**.
   - Install **Understudy**, **Fabric API** and **Simple Voice Chat**.
   - Start the server once, then stop it.
   - Open Simple Voice Chat's server config, set `port = -1`, and start again.
4. Every friend installs the same mods (§3) and joins your Aternos address.
5. Make yourself operator in the Aternos panel (Players → Operators) to use the stage-manager commands.

### C. While you wait for Aternos
The **Essential** mod can host a world for up to 8 friends without port forwarding. Understudy works there,
but Simple Voice Chat does **not** officially support Essential, so expect no voice.

---

## 5. Test it alone (solo)

Cued scares (commands) may target **yourself**, so you can test almost everything with **one account and one
game window**. Automatic scares only ever show you yourself in the mirror; everything else uses your friends.

**Setup:** host locally (§4A), join `localhost` in **survival** mode, click **[Join the cast]** and
**[Allow voice]**, then in the server window type `op YourName` and `understudy intensity creator`. Replace
`YourName` with your Minecraft name below. Cued traps ignore the "alone / played an hour / cooldown" rules, but
never the "no builds nearby" rule, so test them **away from anything you built**.

**Part 1: the creepy part**

| ✔ | Step | What you should see |
|---|---|---|
| ☐ | **1. Teach it you.** Type 3+ chat messages your normal way, place some blocks of **one type**, walk around that area (and down into a cave) for about 2 minutes, and hold **V** to say a few short things. Then run `/understudy status`. | Status shows your chat lines, places, block types and voice clips. |
| ☐ | **2. Stand-In.** Walk about 15 blocks away from that area, then run `/understudy cue standin YourName`. | A copy of you appears at one of your spots, walks your routes, holds your block, types 1–2 lines like you, and may talk in your voice. Walk right up to it and it disappears. |
| ☐ | **3a. Watch.** `/understudy cue scene YourName YourName watch` | "You", 14–32 blocks away, staring at you. Look at it for about 3 s and it walks out of sight. |
| ☐ | **3b. Whisper.** `/understudy cue scene YourName YourName whisper` | A chat line from "you" that you never typed. |
| ☐ | **3c. Evidence.** `/understudy cue scene YourName YourName evidence` | A block near you, from your palette. Click it and it vanishes. |
| ☐ | **3d. Voice.** `/understudy cue scene YourName YourName voice` | Your own voice from right behind you. |

**Part 2: the dangerous part** (go into a cave or mine with torches, away from your builds)

| ✔ | Step | What you should see |
|---|---|---|
| ☐ | **4a. Lights out.** `/understudy cue trap YourName lightsout` | The torches around you go out one by one with a fizz. After about a minute they come back. |
| ☐ | **4b. Echo.** `/understudy cue echo YourName`, then walk. | Your footsteps repeat a beat late, behind you. When you stop, one more step. |
| ☐ | **4c. Sealed in.** Walk 10+ blocks along a narrow tunnel, then `/understudy cue trap YourName sealed` | The tunnel behind you is filled with stone, and the lights go out. |
| ☐ | **4d. Collapse.** Stand on stone above a cave (5–14 blocks drop), `/understudy cue trap YourName collapse` | Cracks appear under you for under a second, then the floor drops. In round 1 the fall stops at one heart. |
| ☐ | **4e. Fake diamonds.** Near a cave with a hollow floor, `/understudy cue trap YourName ore` | Diamond ore appears in a nearby wall. Step up to it and the floor gives way. |
| ☐ | **4f. Lure.** Walk 15–120 blocks from one of your usual spots, then `/understudy cue lure YourName YourName` | "You" call yourself over (a learned line, your voice, or mining noises from that direction). Walk there: "you" crouch-spam and walk off, then an ambush. |

**Part 3: the tension director and the night** (`/understudy dread` shows each player's dread and phase)

| ✔ | Step | What you should see |
|---|---|---|
| ☐ | **5a. Footsteps.** `/understudy cue haunt YourName steps` | Steps walking up behind you. |
| ☐ | **5b. Behind you.** In a dark place: `/understudy cue haunt YourName behind-you`, then turn around. | Breathing behind you. When you turn: a scream, darkness, and its face right in front of yours. |
| ☐ | **5c. The follower.** Walk 15+ blocks in a straight line, then `/understudy cue haunt YourName follower`. Keep walking and glance back now and then. | Something standing on your path behind you. Every time you look away it's closer. Let it reach you. |
| ☐ | **5d. Mirror.** `/understudy cue haunt YourName mirror` | You, standing at one of your usual spots, staring at you. |
| ☐ | **5e. Notes.** `/understudy cue haunt YourName notes` | A book called "Rehearsal notes" in your inventory with your own lines, places and blocks. |
| ☐ | **5f. Knock and chest.** At your base, at night, near a wooden door and a chest: `/understudy cue haunt YourName knock`, then `... chest` | Three knocks (sometimes the door opens, only for you); the chest lid opens and shuts by itself. |
| ☐ | **5g. Torch, hiss, touch, fumble.** `/understudy cue haunt YourName torch` (in front of torches), then `hiss`, `touch`, `fumble` | Torches stutter; a creeper hiss behind you; you flinch as if hit (no damage); two hotbar items swap. |
| ☐ | **5h. Can't sleep.** `/understudy cue bed YourName occupied`, then at night right-click your bed. | "This bed is occupied", and you're lying in it. Look away and it's gone. Try again: still occupied. |
| ☐ | **5i. Woken up.** Next night: `/understudy cue bed YourName wake`, then sleep. | You wake with a bell and darkness, and it's standing at the foot of the bed. |
| ☐ | **5j. Stolen bed.** Put a chest 10+ blocks from your bed with free space, sleep once so the bed is your spawn point, then `/understudy cue bed YourName steal`. | Your bed is gone. It's in the chest. The Playbill says where it went. |
| ☐ | **5k. Automatic.** `/understudy intensity creator`, go alone into a dark cave and just play for 10 minutes. Check `/understudy dread`. | Small things first, then one big scare, then silence. |

**Part 4: the finale**

| ✔ | Step | What you should see |
|---|---|---|
| ☐ | **6. Hunt.** `/understudy danger lethal` (or `hurts`), then `/understudy cue curtain YourName` and walk up to the copy. | "line?", true form, **OFF BOOK**, night, a heartbeat, and you're handed a Spotlight. It chases and hits you. Swords do nothing. Spotlight it 3 times to win: a bow, **CURTAIN**, and the Playbill. |
| ☐ | **7. Lose on purpose.** `/understudy danger hurts`, cue the curtain again, and let it catch you. | **RECAST**: you become a spectator, your chat says "Nobody can hear you", then **RECAST** on screen and you're put back where you were. `/understudy season` shows rage 1. |
| ☐ | **8. Story.** `/understudy season` | Round, stage, wins/losses, rage, and how many performances until the next finale. |
| ☐ | **9. Privacy.** `/understudy forget me`, then `/understudy status` | "You are not in the cast. Nothing about you is recorded." |

**When you're done testing**, run `/understudy reset` and `/understudy intensity standard`: test wins and losses
count toward the real story (3 wins = the true ending).

**What solo mode can't show:**
- the fake "joined the game" message and tab-list entry (that needs the copied friend to be offline);
- a wrong Spotlight accusation, the flicker, chest framing, "left the game", fake deaths and learned "come here"
  lines (they need a second real player).

---

## 6. Test it with friends

Two players, here called **Sam** and **Alex** (Alex is the operator), both in survival. Use
`understudy intensity creator`.

| ✔ | Step | Expected |
|---|---|---|
| ☐ | Both click **[Join the cast]** and **[Allow voice]**. | |
| ☐ | **Sam** chats 3+ lines, places blocks, walks one area for about 2 min, talks a little. Sam types "come here" (in any language) while Alex is 20+ blocks away, and Alex walks over. | Sam's "come here" line is learned. |
| ☐ | Sam **leaves the server**. **Alex**: `/understudy cue standin Sam` | "Sam joined the game", Sam in the tab list with Sam's real skin, walking Sam's spots, typing like Sam. Walk up to it and "Sam left the game". |
| ☐ | Sam rejoins and walks **100+ blocks away**. Alex runs `/understudy cue scene Alex Sam watch`, then the same with `whisper`, `evidence` and `voice`. | Only Alex sees or hears each one. **Sam confirms they saw nothing.** |
| ☐ | Sam stands 10–40 blocks from Alex. Alex runs `/understudy cue scene Alex Sam flicker`, then looks at Sam. | For Alex only, Sam turns into the faceless form for a second. Sam sees nothing. |
| ☐ | Alex goes into a cave alone. `/understudy cue lure Alex Sam` | "Sam" calls Alex with Sam's learned line, Sam's voice or mining noises. Alex walks over: Sam beckons and walks off, then an ambush. |
| ☐ | Alex aims a Spotlight at the **real** Sam. | Sam glows, and Alex hears clapping. |
| ☐ | Both in survival, together. `/understudy cue curtain Sam` | Two Sams, then the hunt. It switches to Sam's or Alex's face and copies their jumps and crouches. Spotlight it to win. |
| ☐ | Sam goes 100+ blocks away. `/understudy cue haunt Alex left-game`, then `... fake-death` | Only Alex reads "Sam left the game" / "Sam fell from a high place". Sam is fine and never left. |
| ☐ | Alex and Sam stand together. `/understudy cue haunt Alex split` | Alex sees Sam waving from 20–40 blocks away. The Sam beside Alex sees nothing. |
| ☐ | `/understudy cue haunt Alex advancement`, then `compass`, then `forgery` | A fake advancement for Sam (only Alex); a compass named Sam; a real sign or book in Sam's words. |
| ☐ | Sam stands 3 blocks from Alex. `/understudy cue dare Alex greeting` | Only Alex gets the card. Crouch 4 times while Sam looks, then run out of sight: "Bravo." and diamonds. |
| ☐ | `/understudy cue dare Alex touch`, and Alex hits Sam while Sam is facing Alex. | "Cue blown". "The Understudy takes your part." |
| ☐ | Leave it on `standard` for a normal play session without cues. | Things happen by themselves, slowly, over days. Use `/understudy dread` to see each player's tension. |

---

## 7. Commands

**Everyone**

| Command | What it does |
|---|---|
| `/understudy consent all` | Join the cast (chat style and habits) |
| `/understudy consent habits` | Join for habits only. Your stored chat lines are deleted, and it never speaks as you. |
| `/understudy consent none` | Decline. Everything about you is deleted, and it never plays you. |
| `/understudy consent voice on` / `off` | Allow voice clips. `off` deletes every clip. |
| `/understudy consent voice self` | Keep voice clips, but only ever play them back to you. `on` shares them again. |
| `/understudy status` | What is stored about you |
| `/understudy cues on` / `off` | Allow or refuse secret cue cards (nobody else is told) |
| `/understudy card` | Read your current cue card again |
| `/understudy card choose <name>` | Your "Director's choice" reward: the Understudy goes after `<name>` next |
| `/understudy forget me` | Delete everything about you, remove your name from the Playbill, and leave the cast |

**Operators ("stage manager")**: the replies are visible only to you, so friends don't know you cued anything.

| Command | What it does |
|---|---|
| `/understudy cue standin <name>` | Play `<name>` now. Normally they're offline; cueing yourself or an online friend works without the fake join or tab row. |
| `/understudy cue scene <viewer> <name> [watch\|whisper\|evidence\|voice\|flicker\|mirror]` | A private scene of `<name>` for `<viewer>` only. Leave out the kind to pick one that fits. |
| `/understudy cue lure <target> <name>` | `<name>` calls `<target>` over to one of `<name>`'s places, then an ambush |
| `/understudy cue trap <target> <collapse\|ore\|lightsout\|sealed>` | A trap on `<target>` now |
| `/understudy cue echo <target>` | Their footsteps follow them for a while |
| `/understudy cue haunt <target> <scare>` | Any scare the tension director knows, now: `steps`, `knock`, `chest`, `torch`, `whisper`, `evidence`, `voice`, `left-game`, `notes`, `echo`, `hiss`, `touch`, `fake-death`, `fumble`, `watch`, `flicker`, `mirror`, `lights-out`, `behind-you`, `follower`, `lure`, `collapse`, `ore`, `sealed`, `split`, `advancement`, `compass`, `forgery` |
| `/understudy cue dare <player> [shadow\|greeting\|stare\|touch\|lure\|isolate\|forgery]` | Write `<player>` a cue card now, from the current situation. Leave out the kind to pick one that fits. |
| `/understudy cue comedy <target>` | The comedy beat now: a bow, or a dance behind their back |
| `/understudy cue bed <target> <occupied\|monsters\|wake\|steal>` | `steal` takes their bed now. The others happen the next time they try to sleep at night. |
| `/understudy dread [player]` | Each player's hidden dread (0–100), their phase (quiet, build, peak, silence) and what's next |
| `/understudy cue curtain <name>` | Run the finale (the hunt) now |
| `/understudy cue end` | Stop the Stand-In, scene, hunt, private scenes and running cues |
| `/understudy fairplay on\|off` | Tell minimap mods (Xaero's) to hide entity radar and cave mode (default on) |
| `/understudy intensity subtle\|standard\|creator` | How soon and how often everything happens |
| `/understudy danger off\|hurts\|lethal` | How dangerous it is (default `lethal`) |
| `/understudy rounds <n>` | Finale wins needed for the true ending (default 3) |
| `/understudy endless true\|false` | Never end; it comes back stronger forever |
| `/understudy season` | Round, stage, wins/losses, rage, and time to the next finale |
| `/understudy reset` | Start the story again from round 1 (what it learned is kept) |
| `/understudy playbill` | Get the Playbill |
| `/understudy enabled true\|false` | Kill switch (also stops voice recording) |

---

## 8. Intensity, danger and timing

Stand-Ins (playing an offline friend) are checked every 30 seconds. Everything that happens to one player is
paced by that player's tension (see "The tension director" in §1).

| | `subtle` | `standard` (default) | `creator` |
|---|---|---|---|
| Learning before a Stand-In | ~40 min, 20 chat lines | ~20 min, 10 chat lines | ~2 min, 3 chat lines |
| Rehearsal days (round 1) | 5 | 3 | 0 |
| Days before traps (round 1) | 8 | 5 | 0 |
| Stand-In cooldown / chance | 2 h / 1.5% | 40 min / 4% | 5 min / 25% |
| Quiet before small things start (per player) | 15 min | 7 min | 40 s |
| Time between small things | ~2.5 min | ~1.5 min | ~20 s |
| Silence after a big scare | 25 min | 12 min | 1 min |
| How fast dread rises | slow | normal | 3× |
| Minimum gap between traps/lures per player | 45 min | 20 min | 3 min |
| Chance of a sleepless night | 15% | 30% | 85% |
| Chance a bed is stolen in a night | 5% | 12% | 50% |
| Dangerous traps per player per session | 1 | 1 | 3 |
| Play time before anything can hurt you | 90 min | 60 min | 5 min |
| Finale after | 12 performances | 7 performances | 3 performances |

**Rage** (0–3) shortens every cooldown and silence by 20% per level, makes dread rise faster and sleepless nights
more likely. Hunts get harder each round:
more damage, more speed.

**Danger:**

| Setting | Traps | Finale |
|---|---|---|
| `off` | None (creepy only: no traps, lures, fumbles or stolen beds; jumpscares and sleepless nights still happen) | A bow and the Curtain |
| `hurts` | Hurt, but never below one heart | The hunt; being caught = recast, never death |
| `lethal` (default) | Can kill from round 2 or when angry | The hunt can kill (then you're recast) |

`lethal` acts as `hurts` when the server has PvP off, and everything is `off` on Peaceful.

- Use `creator` for filming and testing, and `subtle` for a long series where it should feel rare.
- For YouTube, each round works as one "season": slow creepy episodes, then a finale episode. The 3rd win is
  the series finale.

---

## 9. Voice and languages

**Voice** needs **Simple Voice Chat** on the server and every client, because vanilla Minecraft has no voice.
- Voice is a **separate opt-in** (`/understudy consent voice on`).
- It keeps up to **16 clips of 0.5–4 s** of normal proximity talking, stored as the same compressed audio voice
  chat already sends.
- Group calls and whispers are **never** kept.
- There's no speech recognition, AI or translation; it replays your real words, so any language works.
- Every player has an **"Understudy" volume slider** in Simple Voice Chat's settings.
- On Aternos: set `port = -1` in Simple Voice Chat's server config.
- Without Simple Voice Chat, all voice features are skipped and everything else works.

**Chat in any language.** It doesn't understand language and never invents sentences: it replays a friend's
own lines word for word (Kannada or Hindi script, Hinglish, `wru`, `ok da`, emojis), or fills one of their own
habits with your name ("alex come here", "alex??").

**It says the right thing at the right time.** Every line and clip remembers *when* it was said: a greeting
(just after joining), an answer (right after someone else spoke), danger (hurt, a mob close, low health), or a call
that made someone come over. Replays pick the kind that fits the moment, and prefer words **you never heard the
first time**. Nobody ever hears the same replay twice; it would rather stay silent than repeat itself.

**It gets worse.** As the story darkens its voice slows and muffles, then cuts off mid-word, then stutters.
Chat starts slipping in your name, or a word repeated ("wait wait wait").

**Discord.** You can't stop friends from checking on Discord, so it plays around it:
- it strikes when you're alone;
- the flicker happens to the *real* friend, so a Discord alibi doesn't help;
- in the hunt it copies the friend it's dressed as, live;
- when someone is recast, Discord *confirms* "Sam" in chat isn't Sam.

For the scariest games, use Simple Voice Chat's proximity voice instead of Discord.

---

## 10. Privacy and your data

- **Nothing is learned until a player consents.** Voice is a separate opt-in.
- **Only public chat** is learned. `/msg`, `/tell` and commands are never read.
- **Everything is saved on your server**, in the world folder:
  - `<world>/data/understudy.dat`: chat lines, "come here" lines, places, palette, play time, the story
    (round, rage), the Playbill and settings
  - `<world>/understudy/voice/<player-uuid>.clips`: voice clips
- **Nothing is sent anywhere else.** The data only lives on whatever computer runs the server (your PC, or Aternos if you host there), just like your builds and chests. There's no AI, no voice cloning and no website, cloud or external service.
- **Fake chat lines are never signed as the real player**, so they can't be reported to Mojang as that
  player's words.
- `/understudy forget me` and `consent none` delete your data (including "come here" lines), stop any scene of
  you, and replace your name in the Playbill with "someone" (your quoted words are removed too).
- **Everything the mod fakes or changes:**
  - join and leave messages;
  - tab-list entries;
  - chat lines in a player's name;
  - a player-shaped body with their skin;
  - replayed voice clips;
  - blocks and lights changed on one player's screen only;
  - a few real blocks placed at a player's build site;
  - natural blocks broken or placed by traps (never near builds or spawn);
  - items moved (never deleted) between two players' chests;
  - doors opened at night;
  - "left the game" and death messages shown to one player only;
  - a player's bed moved into a chest at night (never deleted; their respawn point is lost until they put it back);
  - two items swapped on a player's hotbar;
  - a book of a player's **own** learned lines, places and blocks, given only to that player;
  - sleep refused on some nights, or a sleeping player woken up;
  - during the hunt: time set to night, and recast players' chat hidden until it ends.
- **Known tells:** `/list` and the server player count show the real number of players, and recombined chat
  doesn't always make sense.

---

## 11. Troubleshooting

| Problem | Fix |
|---|---|
| **"Failed to synchronize registry data" / mismatched mods** when joining | Everyone needs the **same** Minecraft version (1.21.1), Fabric, and the same Understudy / Fabric API / Voice Chat versions as the server. Delete old Understudy jars. |
| **The copy has a default Steve or Alex skin** | The server is in offline mode (`online-mode=false`). Real skins need `online-mode=true` and real accounts. |
| **"The Understudy hasn't learned where X walks yet"** | X must walk around (on the ground, not flying or riding) while in the cast. On `creator`, about 2 minutes is enough. |
| **"No spot X often visits is loaded and out of sight right now"** | Move 10+ blocks away from X's usual area, but stay within about 160 blocks so the chunks are loaded. |
| **"No hidden spot 14-32 blocks from …"** (Watch) | Move to open ground; the scene needs a standable spot 14–32 blocks away. |
| **Whisper says "not enough lines"** | That player must allow chat (`consent all`) and type at least 3 (creator) or 10 (standard) public messages. |
| **Trap says "no natural floor…" / "no hollow floor…"** | Stand on natural stone or dirt (not anything built) with a cave 5–14 blocks below, at least 20 blocks from any build site. |
| **Sealed says "no narrow tunnel behind…"** | Walk at least 10 blocks along a narrow tunnel (not a big cave room) first, then cue it within 20 seconds. |
| **Lure says "no place … 30-120 blocks"** | The friend being imitated must have walked around in this dimension; cued lures accept 12–120 blocks. |
| **The finale just bowed instead of hunting** | Danger is `off`, the server is on Peaceful, or everyone nearby was in creative/spectator. Be in survival. |
| **Nothing scary happens on its own** | Check `/understudy season`: in round 1 it rehearses for a few in-game days first (0 on `creator`). Then run `/understudy dread`: it shows each player's phase and when the next thing is due. Traps also need the player to be alone and to have played long enough. |
| **Can't sleep / the night never skips** | That's a sleepless night: one player who can't sleep means the night isn't skipped. It's at most once per player per night. Turn it down with `/understudy intensity subtle`. |
| **My bed is gone** | Check the chests near your friends' bases and near your bed. The Playbill says where it went. |
| **`cue bed … steal` says "no chest with room"** | It never deletes a bed. Put a chest with a free slot within 24 blocks of the bed (6+ blocks away), or at a friend's build site. |
| **Stuck in spectator after a hunt** | Rejoin; recast players are restored on join. Or use `/gamemode survival`. |
| **No voice at all** | Everyone needs Simple Voice Chat. On Aternos set `port = -1`. On your own PC, allow Java through the firewall. Run `/understudy status` to check the clip count. |
| **"Unknown or incomplete command"** | Stage-manager commands need operator: `op YourName` in the server window. |
| **The mod seems to do nothing** | Check `/understudy enabled true`, `/understudy intensity creator`, `/understudy season` (not "closing night"), and that someone clicked [Join the cast]. |
| **Something else broke** | Send `server/logs/latest.log` and your game's `logs/latest.log`, plus what you did and saw. |

---

## 12. For developers

**Build** (needs JDK 21):
```bash
./gradlew build          # compiles, runs the tests, builds build/libs/understudy-0.6.0+1.21.1.jar
./gradlew test           # tests only
./gradlew runServer      # dev server in ./run (set online-mode=false in run/server.properties to test offline)
./gradlew runClient --args="--username Sam"   # dev client; open a second one as another name
```

The dev client and server load Simple Voice Chat **2.5.33** (`modLocalRuntime`), because newer Voice Chat jars
were built with a newer Loom than this project uses. Players can use any current Voice Chat; the mod compiles
against Voice Chat API 2.5.0, which newer versions stay compatible with.

**Layout:**

| Path | What's there |
|---|---|
| `src/main/java/dev/understudy/UnderstudyMod.java` | Entry point: registration and event wiring |
| `director/Director.java` | Learning, the Stand-In, stages, the finale and rounds, damage rules, the Spotlight, wiring |
| `director/Tension.java` | The tension director: senses each player, picks the scare that fits, runs it |
| `director/Dread.java` | Per-player dread and pacing (quiet → build → peak → silence); no Minecraft types, fully tested |
| `director/Scare.java` / `Situation.java` | Every scare, when it fits (weights by place, stage, danger), and the moment it reads |
| `director/Nightmares.java` | Small per-player scares: steps, knock, chest, torch, hiss, touch, left the game, fake death, fumble, notes |
| `director/Apparitions.java` | Behind you (jumpscare) and the follower |
| `director/Insomnia.java` | Sleepless nights, the body in your bed, waking up, stolen beds |
| `director/SplitCast.java` | Act III private scenes, including the flicker |
| `director/Traps.java` | Collapse, fake ore, lights out, sealed in; fairness rules and fall protection |
| `director/Lure.java` | Learned-call lures, the beckoning figure, the ambush runner |
| `director/Hunt.java` | The finale hunt: disguises with live mimicry, Spotlight hits, recasting |
| `director/CallLearner.java` | Learns "come here" lines by watching who walks over |
| `director/Ambience.java` | The footstep echo |
| `director/Mischief.java` | Chest framing and doors during Stand-Ins |
| `director/Stagecraft.java` | Shared rules (natural blocks, base zones, alone) and private sounds |
| `director/ChatStyle.java` | Per-player word-chain chat style (no AI) |
| `director/FakePresence.java` | Fake join/leave messages and tab-list rows |
| `entity/UnderstudyEntity.java` | The body: per-player visibility, true form, costumes |
| `data/` | Save data (`CastMember`, `UnderstudyData`, `Season`, `Danger`, `Intensity`, Playbill) |
| `voice/` | Voice clip store and the optional Simple Voice Chat plugin (`voice/svc`) |
| `mixin/` | Tab-list packet accessor; learning from real block placements |
| `src/client/java/…` | Renderer (real skin or true form) and fake chat display |
| `src/test/java/…` | JUnit tests: chat style, voice store, save data, seasons, call learning, chest framing, dread pacing, scare rules |

**Release checklist:**
1. `./gradlew build` passes, including the tests.
2. Run the solo test (§5) on a real client.
3. Bump `mod_version` in `gradle.properties`.
4. Upload `build/libs/understudy-<version>+1.21.1.jar` to Modrinth (Fabric, 1.21.1). Fabric API is required;
   Simple Voice Chat is optional.

---

## 13. Roadmap

- [ ] Real-client test pass and screenshots
- [ ] Publish on Modrinth, then get it accepted on Aternos
- [ ] Tuning from real play sessions (how often, how hard)
- [ ] Singleplayer "cast of one" mode (continuing your builds while you're away)
- [ ] NeoForge build
- [ ] Newer Minecraft versions (26.x)

---

MIT License · Understudy is an original mod and is not affiliated with or based on any other game or mod.
