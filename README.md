# Understudy

**A Minecraft horror mod that learns your friends, plays them while they're away, and then comes for you.**

Minecraft Java **1.21.1** · **Fabric** · server and every player · version 0.9.1 (alpha)

> You log in to your shared base. *"Sam joined the game."* Sam walks to the farm the way Sam always does,
> types "ok da" the way Sam always types, adds a few planks to the wall, and logs off.
> Later the real Sam logs in.
> "Thanks for finishing the wall." – "…I wasn't even on."
>
> That night, alone in the mine, you get a message from Sam: *"vaa inga, diamonds"*. Sam is on Discord,
> at home. You go anyway.
>
> Weeks later, the four of you are in a cave together when your heartbeat starts. The torches burn low and die
> as it races. One of you is not one of you.

**Status:** playable alpha, tested with unit tests and server bots. It has not been published on Modrinth or CurseForge,
so build the jar from source (see [For developers](#12-for-developers)).

**Built with:** Java 21, Fabric and Mixin, Gradle, JUnit 5, and Node.js with mineflayer for end-to-end tests.

**Engineering highlights**
- Pacing, save data and chat selection are mostly plain Java, so unit tests cover them without starting Minecraft.
- Per-viewer packets let one player see a scene that nobody else receives. The bot tests check both sides.
- Moving a player's items is recorded before it happens, so a crash cannot lose them.
- Learning is opt-in, data stays in the world folder, and any player can delete theirs with one command.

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
9. [Languages and Discord](#9-languages-and-discord)
10. [Privacy and your data](#10-privacy-and-your-data)
11. [Troubleshooting](#11-troubleshooting)
12. [For developers](#12-for-developers)
13. [Roadmap](#13-roadmap)

---

## 1. How it works

In theatre, an **understudy** learns an actor's part by watching them, then performs it when the actor is
absent. This mod does that to your friend group. Then, one night, it stops performing.

### Consent first: the "audition"
On first join every player gets a chat prompt:

| Button | Meaning |
|---|---|
| **[Join the cast]** | It may learn your chat style and your habits |
| **[Habits only]** | It may look and move like you, but **never speaks as you** |
| **[Decline]** | It never learns from you and never plays you |

Nothing is recorded until a player says yes. `/understudy forget me` deletes everything at any time.
(Traps and the Unmasking are part of the world, so they can happen to anyone playing on it.)

### What it learns

| What | How |
|---|---|
| **How you type** | It stores your **public** chat lines and replays **your own words**, copying your habits (all lowercase, no full stops). It doesn't know any language, so Kannada, Hindi, Hinglish, `wru`, `ok da` all work. |
| **How you call people** | When you send a message and a friend who was 16+ blocks away walks to that spot within a minute, that line is remembered as one of your "come here" lines. It never reads the words, so it works in any language. |
| **Where you go** | Every 2 seconds it notes where you're standing, which gives it your favourite spots and routes. |
| **What you build with** | The blocks you actually place, and where you were building. |

### The story: it starts small and gets worse
The story clock counts **minutes actually played** on the world (not in-game days, so `/time set` and sleeping
don't change it). At standard intensity:

| Stage | When | What can happen |
|---|---|---|
| **Rehearsal** | First 20 min | Only small signs: footsteps behind you, a knock at night, a chest lid, a torch stuttering |
| **Performing** | 20–45 min | Stand-Ins, private scenes, things your friends will deny, sleepless nights |
| **Dangerous** | 45 min on | Traps, lures, jumpscares, the follower, and (rarely) **the Unmasking** |

A first session at standard feels roughly like this: a small sign in the first 10–15 minutes, the first time you
see "a friend" who isn't there around 25–40 minutes, and the first real scare around 45–60 minutes.

### The tension director: why it never feels random
It doesn't roll dice on a timer. It paces every player like a horror film, separately:

1. **Quiet.** Nothing happens for a while, long enough to relax.
2. **Build.** Two to four small wrong things: a knock on your door, footsteps behind you, a chest opening by
   itself, a whisper, "Sam left the game" while Sam is standing next to you.
3. **Peak.** One real scare: it's behind you, something follows you, the lights die, a lure, a trap.
4. **Silence.** A long rest, so the next one lands.

Under the hood every player has a hidden **dread** level. Being **alone, underground, in the dark or out at
night** raises it; being **with friends, or at home in daylight**, lowers it. High dread makes the build shorter
and the peak come sooner.

- **Friends aren't hit at the same moment.** Each player's clock starts at a different point.
- **One big scare at a time.** The whole group gets at most one big scare every few minutes (4 at standard).
- **It picks what fits where you are.** Knocking only happens at your base at night with a door nearby. Lights
  out only where there are torches. Echoes only underground. Traps only when you're alone.
- **It waits for real danger to pass.** A big scare holds back while a monster you can see is within 8 blocks
  (or one is chasing you), or while you're low on health. A zombie behind a cave wall doesn't count.
- It never repeats the same scare twice in a row on you.

### Stand-In
When a friend is **offline**, or online but **away** (AFK for 3 minutes, 150+ blocks from everyone, or in another
dimension), it plays them for the others:
- If they're offline: "**Sam joined the game**", and Sam appears in the **tab list with Sam's real skin**.
- If they're online but away: no join message (Sam is already in the list). The real Sam never sees it.
- "Sam" walks Sam's usual spots, opens doors and holds Sam's favourite block.
- It types 1–2 lines in Sam's style. Ask "sam?" and it may answer. When it has nothing to say it types
  **"line?"**, theatre slang for a forgotten line. That's its tell.
- It leaves a few blocks from Sam's palette at Sam's build spot. With danger on it may **move a stack or two from
  another friend's chest into Sam's chest**, so Sam gets blamed (items are only ever moved, never deleted), and at
  night it leaves up to two doors open.
- Then "**Sam left the game**". Get within 5 blocks or hit it and it leaves at once. If the real Sam comes back
  (logs in, stops being AFK, or walks over), it's gone first.

### Private scenes
Everyone is online, but **only one player** sees each scene:

| Scene | What one player experiences | What everyone else sees |
|---|---|---|
| **Watch** | "Sam" standing 14–32 blocks away, staring. Once noticed, it walks off and is gone. | Nothing. The body is never sent to them and makes no sound. |
| **Whisper** | A chat line from Sam that only they received | Nothing, including Sam |
| **Flicker** | The **real** Sam, standing right there, turns into the faceless form for a moment | Nothing. Sam can swear on Discord it's them; you saw what you saw. |
| **Mirror** | **You**, standing at one of your usual spots, staring back at you. Then you walk away. | Nothing |

Watch only runs while the real Sam is 96+ blocks away or in another dimension. The music cuts out right before most scenes.

### Small wrong things (the build-up)
Each happens to **one player only**. The friend next to you heard nothing.

| | What happens |
|---|---|
| **Footsteps** | Four steps walking up behind you, on whatever you're standing on. Turn around: nothing. |
| **Knock** | Three slow knocks on your base's door at night. Nobody is there. |
| **Chest** | A chest in your base opens and closes by itself. |
| **Torch** | The torches in front of you stutter out and come back. |
| **"Left the game"** | "Sam left the game", in your chat only, while Sam never left. A while later, "Sam joined the game". |
| **Rehearsal notes** | A book appears in your inventory: *your* chat lines, the places you stand most (with coordinates), the blocks you build with. "I've been practising you." |
| **Hiss** | A creeper hisses right behind you. There's no creeper. (Dangerous stage) |
| **Fake death** | "Sam fell from a high place", in your chat only, while Sam is far away and fine. Sometimes "Sam was slain by *you*". (Dangerous stage) |
| **Whisper** | The private scene above. |

### Big scares (the peak)

| | What happens |
|---|---|
| **Behind you** | It stands right behind you, breathing. Turn around and it's in your face: a scream, darkness, gone. Never any damage. If you never turn around, the Playbill tells you how long it stood there. Once per session. |
| **The follower** | It walks **your exact path**, a few seconds behind you, sometimes wearing a far-away friend's face. Look at it and it stops. Look away and it's closer. If it reaches you, you feel it. |
| **Watch, flicker, mirror** | The private scenes above. |
| **Lights out, lures, traps** | Below. |

### Dues

At dawn from Performing onward, you have about a **one-in-two chance** of receiving a private torn note. A day spent mostly building lowers the chance to about one in five. After two task days you get a break. After two free days you get an offer if there is a fresh task you can do. An unfinished note gets the next day to finish. Your friends only see their own notes.

The task draws on your tools, local terrain, creatures, recipes and friends. An empty-handed player might chop logs or reach a landmark. A player with water and a fishing rod might have to fish at night. The note tells you what counts, and the private bar shows progress and debt. Read it again with `/understudy dues` or exchange it once with `/understudy dues reroll`.

Debt grows while a note is open, faster at night. At standard intensity, finishing pays **30** points, or **15** the next day. Partial progress reduces the missed-dawn charge. Three completions in a row pay another **20**. Free days cool debt by **5**. Debt survives death and caps at **100**. Subtle slows the changes and Creator speeds them up.

As debt rises through **Calm, Restless, Hungry, Hunting and Called to stage**, you may taste spoiled food, find a fresh nick in your tool, hear mobs approaching or lose an item. Each consequence gets a private message and uses the group's scare budget. The Unmasking takes priority. Danger controls how far it can go. Kill-a-friend tasks require both effective lethal danger and the host's explicit betrayal switch.

Social notes pause debt while the partner is unreachable. If they stay offline for ten real minutes, `/understudy dues reroll` offers a free solo note. If they’re still offline at the late deadline, the note is cut and you get a free day.

**Lost property** is a real chest 150–300 blocks away. Read the book for a clue. Finishing your note reveals exact coordinates. After two game days an untouched chest can move once its area and a new hiding place are loaded. A new clue follows. If the Understudy wears your gear, catch it with the Spotlight or bring it down. When it takes your bed, the others can still skip the night, even if the host pauses Dues.

### Nights
Some nights a bed scare happens to **one player on the whole server, at most once a night**. It never stops the
night from being skipped:

| | What happens |
|---|---|
| **Occupied** | Someone is already in your bed, **wearing your face**. Look away and it's gone. Try again and you sleep. |
| **Wake** | You fall asleep, and wake up a moment later with it standing at the foot of the bed. You can go back to sleep. (Dangerous stage) |

### Traps and lures (danger on, "Dangerous" stage)
These only happen to a player who is **alone** (nobody within 48 blocks), so nobody can confirm what they saw,
and who has played on the world for at least 45 minutes (standard).

| | What happens |
|---|---|
| **Lure** | A friend calls you over. It never uses a fixed message: it uses one of that friend's own learned "come here" lines (never the same one twice on you), or the sound of someone mining over there. The spot is always a place that friend really goes. As you get close you see the friend there (only you), crouch-spamming, and walking off out of sight. Then the ambush. |
| **Ambush** | Diamonds in the wall over a hollow floor; or the tunnel behind you sealed, your lights going out, and something running at you that nobody else can see. |
| **Floor collapse** | The natural floor under you cracks for under a second (jump!), then drops into the cave below. |
| **Fake diamonds** | Only you see diamond ore in a cave wall. Step up to mine it and the floor gives way. |
| **Lights out** | The torches around you go out one by one, farthest first, **only on your screen**. Your friend standing next to the same torches sees them lit. |
| **Sealed in** | In a narrow tunnel, the way you came is filled with the tunnel's own stone, behind your back. |
| **Echo** | Underground, your footsteps repeat a beat late, behind you. When you stop, one more step. |

**Rules that keep it fair:**
- It only ever breaks or places **natural** blocks (stone, deepslate, tuff, dirt, netherrack…).
- **Your base is protected, whoever you are.** Anywhere **anyone** has built (players who declined the cast too)
  is off-limits, along with the area around it. One bed, chest, furnace, crafting table or door is enough to mark
  a base. It also never acts near spawn.
- No lava, no void, no water landings that make it pointless. Falls are 5–14 blocks.
- **Trap falls leave you at least 4 hearts** unless danger is `lethal` and you've already lived through an Unmasking.
- At most one dangerous trap per player per play session (3 on creator), with a cooldown between haunts.

### The Unmasking (rare)
Not every session has one. When **two or more of you are together, at night or underground**, late enough in the
story (Dangerous stage), it can happen, at most once a session:

1. **The warning.** Your heartbeat starts, the dark closes in, and the torches around you start to gutter: they
   burn low with a weak blue flame and die one by one (each of you sees your own lights do it). Footsteps come
   closer out of the dark. Deep, low music.
2. **It's here.** A clone of one of you walks out of the dark, **wearing a friend's face**, copying their
   crouches, jumps and what they're holding. It changes faces when the dark beats, so "I'm the one jumping" on
   Discord doesn't help.
3. **Your heart is the clock.** The closer it gets, or the lower your health, the faster your heartbeat, and the
   more of the lights around you are out. You can hear it walking.
4. **The dark presses in.** In `hurts` and `lethal`, everyone slowly loses health as the dark grows stronger. The drain stops at one heart. In `off`, the Unmasking deals no damage. Darkness pulses last longer, you slow down, and the clone speeds up. A hit briefly blinds you and spikes your heartbeat.
5. **The Spotlight is the weapon.** Shine it at the clone (you'll see the beam) and it's **exposed** for a few
   seconds: its real form, its real name in red. **Only while it's exposed** can swords and arrows hurt it. Each
   exposure pauses the pressure. In `hurts` and `lethal`, it also gives everyone a heart back. Shine it at your real friend instead and
   they're blinded for a moment, and the clone takes someone else's face.
6. **"Dying" isn't death.** If it would kill you, you black out and wake up a short way off on low health. Your
   things are in **one of three chests** nearby (the other two are empty). Grab them and get back in the fight. Black out a
   second time and you're out of the show for the rest of it. If everyone has blacked out (or you're alone), it
   walks away.
7. **The end.** Kill it and it takes a bow, the lights come back, and everything goes silent. If it outlasts you,
   it walks away **wearing one of your faces**, and that's who the next Stand-In plays.

Anyone without a Spotlight is handed one when the clone appears. With danger `off`, running out of time still causes a blackout and moves items into a nearby chest. You wake up with the same health and food.

### The Spotlight (counterplay)
Craft: **spyglass + glowstone dust + paper** (shapeless), or find it in the Tools creative tab. Right-click
it at a suspect up to 32 blocks away. It recharges in 1 minute (a few seconds during the Unmasking).

| Target | Result |
|---|---|
| **The Understudy** | Caught: in a Stand-In it's forced out and stays away twice as long. A lure's runner vanishes. In the Unmasking it's exposed. |
| **Your real friend** | They glow for 10 s, you hear distant clapping, and the Understudy comes back sooner. In the Unmasking they're blinded and the clone swaps faces. |

### Things your friends will deny
Scares built to survive a Discord call: you saw it, your friend truthfully says it never happened, and you're both right.

| | What happens |
|---|---|
| **Split** | You're standing next to Sam. Sam is also over there on the hill, waving at you. The Sam beside you sees nothing. |
| **Death lie** | Only you read "Sam fell from a high place", and Sam's body is lying over there. Sam is fine. |
| **False advancement** | Only you read "Sam has made the advancement [We Need to Go Deeper]". Sam has never been to the Nether. |
| **Forgery** | A real sign, or a book signed by Sam in a chest you use, in Sam's own words. Anyone can read it. Sam never wrote it. |

### The show
- **Title cards** at nightfall: "ACT II / Night 4".
- **Previously on Understudy...** when you join: a vague recap and a promise ("Tonight it plays: Jordan"). It keeps it.
- **The Playbill**: a book of everything it did (who it played, the traps, who it framed), with an awards page:
  most haunted, most impersonated.
- **Event log** in `world/understudy/events.log`: real time, game day and what happened, for editing the video.

---

## 2. Requirements

| | |
|---|---|
| Minecraft | Java Edition **1.21.1** |
| Loader | **Fabric Loader** 0.16 or newer |
| Required mod | **Fabric API** for 1.21.1 |
| Where | **Server and every player** need the same mods |
| Players | The scares need **2+ players** for real games; a solo test mode exists (see §5) |
| Skins | Copying real skins needs an **online-mode** server (normal accounts). Offline-mode shows default skins. |
| Hosting | Java **21** to run your own server; Aternos handles that for you |

No voice chat mod is needed. (Versions before 0.8 had optional voice clips; they're gone, and old clip files are
deleted from the world the first time 0.8 starts.)

---

## 3. Install (every player)

1. Download the Fabric installer: <https://fabricmc.net/use/installer/>
2. Run it → **Client** → Minecraft **1.21.1** → **Install**.
3. In the Minecraft Launcher pick the **fabric-loader-1.21.1** profile, press **Play** once, then close the game.
   This creates the `mods` folder.
4. Put these jars in your `mods` folder:
   - `understudy-0.9.1+1.21.1.jar`
   - `fabric-api-…+1.21.1.jar`

   | System | Mods folder |
   |---|---|
   | Windows | Press **Win+R**, type `%appdata%\.minecraft\mods` |
   | Mac | Finder → Go → Go to Folder → `~/Library/Application Support/minecraft/mods` |
   | Linux | `~/.minecraft/mods` |

5. Start the game with the **fabric-loader-1.21.1** profile.

If you had an older Understudy jar, delete it first; only one version may be in the folder. You can also remove
Simple Voice Chat if you only installed it for Understudy.

---

## 4. Host a server

### A. Your own computer (testing, or friends on the same Wi-Fi)
These steps use the play kit (`Understudy-Play-Kit.zip`), a ready server folder that is shared with testers and is not in
this repository. Without it, set up a Fabric 1.21.1 server and put the two jars from §3 in its `mods` folder.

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
6. If Windows Firewall asks, click **Allow** (needed for friends).

### B. Aternos (friends anywhere)
Aternos only installs mods that are **published publicly on Modrinth or CurseForge** and that Aternos has
accepted. You can't upload your own jar there.

1. Publish Understudy on Modrinth as **Public** (Unlisted projects don't show up for Aternos).
2. In the Aternos panel go to **Mods** → **"Missing something?"** and suggest
   `https://modrinth.com/mod/understudy`. Aternos reviews it by hand, which takes days to weeks.
3. Once it's listed: set **Software → Fabric → 1.21.1**, install **Understudy** and **Fabric API**, and start.
4. Every friend installs the same mods (§3) and joins your Aternos address.
5. Make yourself operator in the Aternos panel (Players → Operators) to use the stage-manager commands.

### C. While you wait for Aternos
The **Essential** mod can host a world for up to 8 friends without port forwarding. Understudy works there.

---

## 5. Test it alone (solo)

Cued scares (commands) may target **yourself**, so you can test almost everything with **one account and one
game window**. Automatic scares only ever show you yourself in the mirror; everything else uses your friends.

**Setup:** host locally (§4A), join `localhost` in **survival** mode, click **[Join the cast]**, then in the
server window type `op YourName` and `understudy intensity creator`. Replace `YourName` with your Minecraft name
below. Cued traps ignore the "alone / played long enough / cooldown" rules, but never the "no builds nearby" rule,
so test them **away from anything you built**.

**Part 1: the creepy part**

| ✔ | Step | What you should see |
|---|---|---|
| ☐ | **1. Teach it you.** Type 3+ chat messages your normal way, place some blocks of **one type**, and walk around that area (and down into a cave) for about 2 minutes. Then run `/understudy status`. | Status shows your chat lines, places and block types. |
| ☐ | **2. Stand-In.** Walk about 15 blocks away from that area, then run `/understudy cue standin YourName`. | A copy of you appears at one of your spots, walks your routes, holds your block and types 1–2 lines like you. Walk right up to it and it disappears. |
| ☐ | **3a. Watch.** `/understudy cue scene YourName YourName watch` | "You", 14–32 blocks away, staring at you. Look at it for about 3 s and it walks out of sight. |
| ☐ | **3b. Whisper.** `/understudy cue scene YourName YourName whisper` | A chat line from "you" that you never typed. |

**Part 2: the dangerous part** (go into a cave or mine with torches, away from your builds)

| ✔ | Step | What you should see |
|---|---|---|
| ☐ | **4a. Lights out.** `/understudy cue trap YourName lightsout` | The torches around you go out one by one with a fizz. After about a minute they come back. |
| ☐ | **4b. Echo.** `/understudy cue echo YourName`, then walk. | Your footsteps repeat a beat late, behind you. When you stop, one more step. |
| ☐ | **4c. Sealed in.** Walk 10+ blocks along a narrow tunnel, then `/understudy cue trap YourName sealed` | The tunnel behind you is filled with stone, and the lights go out. |
| ☐ | **4d. Collapse.** Stand on stone above a cave (5–14 blocks drop), `/understudy cue trap YourName collapse` | Cracks appear under you for under a second, then the floor drops. You land with at least 4 hearts. |
| ☐ | **4e. Fake diamonds.** Near a cave with a hollow floor, `/understudy cue trap YourName ore` | Diamond ore appears in a nearby wall. Step up to it and the floor gives way. |
| ☐ | **4f. Lure.** Walk 15–120 blocks from one of your usual spots, then `/understudy cue lure YourName YourName` | "You" call yourself over (a learned line, or mining noises from that direction). Walk there: "you" crouch-spam and walk off, then an ambush. |

**Part 3: the tension director and the night** (`/understudy dread` shows each player's dread and phase)

| ✔ | Step | What you should see |
|---|---|---|
| ☐ | **5a. Footsteps.** `/understudy cue haunt YourName steps` | Steps walking up behind you. |
| ☐ | **5b. Behind you.** In a dark place: `/understudy cue haunt YourName behind-you`, then turn around. | Breathing behind you. When you turn: a scream, darkness, and its face right in front of yours. |
| ☐ | **5c. The follower.** Walk 15+ blocks in a straight line, then `/understudy cue haunt YourName follower`. Keep walking and glance back now and then. | Something standing on your path behind you. Every time you look away it's closer. Let it reach you. |
| ☐ | **5d. Mirror.** `/understudy cue haunt YourName mirror` | You, standing at one of your usual spots, staring at you. |
| ☐ | **5e. Notes.** `/understudy cue haunt YourName notes` | A book called "Rehearsal notes" in your inventory with your own lines, places and blocks. |
| ☐ | **5f. Knock and chest.** At your base, at night, near a wooden door and a chest: `/understudy cue haunt YourName knock`, then `... chest` | Three knocks on the door; the chest lid opens and shuts by itself. |
| ☐ | **5g. Torch and hiss.** `/understudy cue haunt YourName torch` (in front of torches), then `hiss` | Torches stutter; a creeper hiss behind you. |
| ☐ | **5h. Can't sleep.** `/understudy cue bed YourName occupied`, then at night right-click your bed. | "This bed is occupied", and you're lying in it. Look away and it's gone. Try again: you sleep. |
| ☐ | **5i. Woken up.** Next night: `/understudy cue bed YourName wake`, then sleep. | You wake with a bell and darkness, and it's standing at the foot of the bed. |
| ☐ | **5j. Automatic.** `/understudy intensity creator`, go alone into a dark cave and just play for 10 minutes. Check `/understudy dread`. | Small things first, then one big scare, then silence. |

**Part 4: the Unmasking**

| ✔ | Step | What you should see |
|---|---|---|
| ☐ | **6. Unmasking.** `/understudy danger hurts`, go somewhere dark, then `/understudy cue unmasking`. | Heartbeat, the dark closing in, torches burning blue and dying one by one, footsteps in the dark. A copy of you walks out. You lose health slowly. Spotlight it (you get one if you don't have one) and hit it while it's exposed until it bows. |
| ☐ | **7. Blackout.** Cue it again and let it get you. | You black out and wake up nearby on low health. Your things are in one of the three chests close by. Alone, it then ends: "It walked away". |
| ☐ | **8. Story.** `/understudy season` | Stage, minutes into the story, Unmaskings survived and lost. |
| ☐ | **9. Privacy.** `/understudy forget me`, then `/understudy status` | "You are not in the cast. Nothing about you is recorded." |

**When you're done testing**, run `/understudy reset` and `/understudy intensity standard`.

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
| ☐ | Both click **[Join the cast]**. | |
| ☐ | **Sam** chats 3+ lines, places blocks and walks one area for about 2 min. Sam types "come here" (in any language) while Alex is 20+ blocks away, and Alex walks over. | Sam's "come here" line is learned. |
| ☐ | Sam **leaves the server**. **Alex**: `/understudy cue standin Sam` | "Sam joined the game", Sam in the tab list with Sam's real skin, walking Sam's spots, typing like Sam. Walk up to it and "Sam left the game". |
| ☐ | Sam rejoins and walks **200+ blocks away** (or stands still for 3 minutes). Alex: `/understudy cue standin Sam` | Alex sees "Sam" at Sam's spots; **Sam sees nothing**. When Sam comes back it's gone. |
| ☐ | Sam stays far away. Alex runs `/understudy cue scene Alex Sam watch`, then the same with `whisper`. | Only Alex sees each one. **Sam confirms they saw nothing.** |
| ☐ | Sam stands 10–40 blocks from Alex. Alex runs `/understudy cue scene Alex Sam flicker`, then looks at Sam. | For Alex only, Sam turns into the faceless form for a second. Sam sees nothing. |
| ☐ | Alex goes into a cave alone. `/understudy cue lure Alex Sam` | "Sam" calls Alex with Sam's learned line or mining noises. Alex walks over: Sam beckons and walks off, then an ambush. |
| ☐ | Alex aims a Spotlight at the **real** Sam. | Sam glows, and Alex hears clapping. |
| ☐ | Both together at night or underground. `/understudy cue unmasking` | Heartbeats, pulsing dark, lights going out. A clone with Sam's or Alex's face. Spotlight it, then hit it while it's exposed. Wrong target: your friend is blinded. |
| ☐ | Sam goes 100+ blocks away. `/understudy cue haunt Alex left-game`, then `... fake-death` | Only Alex reads "Sam left the game" / "Sam fell from a high place". Sam is fine and never left. |
| ☐ | Alex and Sam stand together. `/understudy cue haunt Alex split` | Alex sees Sam waving from 20–40 blocks away. The Sam beside Alex sees nothing. |
| ☐ | `/understudy cue haunt Alex advancement`, then `forgery` | A fake advancement for Sam (only Alex); a real sign or book in Sam's words. |
| ☐ | Leave it on `standard` for a normal play session. | Small signs early, then more. Use `/understudy dread` to see each player's tension. |

---

## 7. Commands

**Everyone**

| Command | What it does |
|---|---|
| `/understudy consent all` | Join the cast (chat style and habits) |
| `/understudy consent habits` | Join for habits only. Your stored chat lines are deleted, and it never speaks as you. |
| `/understudy consent none` | Decline. Everything about you is deleted, and it never plays you. |
| `/understudy dues` | Read your note, progress, debt and latest clue |
| `/understudy dues reroll` | Exchange your note once |
| `/understudy status` | What is stored about you |
| `/understudy forget me` | Delete everything about you, remove your name from the Playbill, and leave the cast |

**Operators ("stage manager")**: the replies are visible only to you, so friends don't know you cued anything.

| Command | What it does |
|---|---|
| `/understudy cue dues <player>` | Give a private task now |
| `/understudy dues <player>` | Check their note and debt privately |
| `/understudy dues on\|off` | Enable or pause Dues for everyone (default on) |
| `/understudy dues betrayal on\|off` | Allow lethal betrayal tasks when danger is lethal (default off) |
| `/understudy cue standin <name>` | Play `<name>` now. If they're offline or away it's the real thing; cueing yourself or a friend standing with you shows "two of them". |
| `/understudy cue scene <viewer> <name> [watch\|whisper\|flicker\|mirror]` | A private scene of `<name>` for `<viewer>` only. Leave out the kind to pick one that fits. |
| `/understudy cue lure <target> <name>` | `<name>` calls `<target>` over to one of `<name>`'s places, then an ambush |
| `/understudy cue trap <target> <collapse\|ore\|lightsout\|sealed>` | A trap on `<target>` now |
| `/understudy cue echo <target>` | Their footsteps follow them for a while |
| `/understudy cue haunt <target> <scare>` | Any scare the tension director knows, now: `steps`, `knock`, `chest`, `torch`, `whisper`, `left-game`, `notes`, `echo`, `hiss`, `fake-death`, `watch`, `flicker`, `mirror`, `lights-out`, `behind-you`, `follower`, `lure`, `collapse`, `ore`, `sealed`, `split`, `advancement`, `forgery` |
| `/understudy cue bed <target> <occupied\|wake>` | What happens the next time they try to sleep at night |
| `/understudy cue unmasking` | Start the Unmasking now, around the players near you (or everyone, from the console) |
| `/understudy dread [player]` | Each player's hidden dread (0–100), their phase (quiet, build, peak, silence) and what's next |
| `/understudy cue end` | Stop whatever is running: Stand-In, scenes, the Unmasking |
| `/understudy fairplay on\|off` | Tell minimap mods (Xaero's) to hide entity radar and cave mode (default on) |
| `/understudy intensity subtle\|standard\|creator` | How soon and how often everything happens |
| `/understudy danger off\|hurts\|lethal` | How dangerous it is (default `hurts`) |
| `/understudy season` | Stage, minutes into the story, Unmaskings survived and lost, danger and intensity |
| `/understudy reset` | Start the story again (what it learned is kept) |
| `/understudy playbill` | Get the Playbill |
| `/understudy enabled true\|false` | Start or stop scares and Dues. Existing lost property stays in its chest. |

---

## 8. Intensity, danger and timing

Stand-Ins are checked every 30 seconds. Everything that happens to one player is paced by that player's tension
(see "The tension director" in §1). All times are **minutes actually played** on the world.

| | `subtle` | `standard` (default) | `creator` |
|---|---|---|---|
| Learning before a Stand-In | ~40 min, 20 chat lines | ~20 min, 10 chat lines | ~2 min, 3 chat lines |
| Only small signs (Rehearsal) | first 40 min | first 20 min | first 3 min |
| Traps, lures and the worst scares from | 120 min | 45 min | 10 min |
| Stand-In cooldown / chance | 2 h / 1.5% | 40 min / 4% | 5 min / 25% |
| Quiet before small things start (per player) | 15 min | 7 min | 90 s |
| Time between small things | ~2.5 min | ~1.5 min | ~30 s |
| Silence after a big scare | 25 min | 12 min | 4 min |
| Big scares for the whole group, at most one every | 10 min | 4 min | 2.5 min |
| How fast dread rises | slow | normal | 2× |
| Minimum gap between traps/lures per player | 45 min | 20 min | 3 min |
| Chance of a bed scare on a night | 15% | 30% | 60% |
| Dangerous traps per player per session | 1 | 1 | 3 |
| Play time before anything can hurt you | 90 min | 45 min | 5 min |

**Danger:**

| Setting | Traps | The Unmasking |
|---|---|---|
| `off` | None (creepy only: no traps or lures; jumpscares and bed scares still happen) | No mod damage. The dark presses in. A timeout blackout preserves health and food. |
| `hurts` (default) | Hurt, but falls leave you at least 4 hearts | Blackouts instead of death; your things go into a nearby chest |
| `lethal` | Can kill once you've lived through an Unmasking | Same as `hurts`: the Unmasking never kills for real |

`lethal` acts as `hurts` when the server has PvP off, and everything is `off` on Peaceful.

Switching to `off` mid-game takes effect at once. The mod's poison, hunger, blindness and slowness come off everyone
online, and any lava or magma that Dues placed turns back into water and dirt (where it's still there). Effects from
anything else, and lava a player placed, are left alone.

If the server crashes while the mod is moving someone's things into a chest, nothing is lost. The move is written
down first, and anything that ended up nowhere is given back the next time that player joins.

- Use `creator` for filming and testing, and `subtle` for a long series where it should feel rare.
- For YouTube: slow creepy episodes, and the Unmasking as the episode everyone remembers.

---

## 9. Languages and Discord

**Chat in any language.** It doesn't understand language and never invents sentences: it replays a friend's
own lines word for word (Kannada or Hindi script, Hinglish, `wru`, `ok da`, emojis), or fills one of their own
habits with your name ("alex come here", "alex??").

**It says the right thing at the right time.** Every line remembers *when* it was said: a greeting (just after
joining), an answer (right after someone else spoke), danger (hurt, a mob close, low health), or a call that made
someone come over. Replays pick the kind that fits the moment, and prefer words **you never saw the first time**.
Nobody ever gets the same replay twice; it would rather stay silent than repeat itself.

**It gets worse.** As the story darkens, its chat starts slipping in your name, or a word repeated ("wait wait wait").

**Discord.** You can't stop friends from checking on Discord, so it plays around it:
- it strikes when you're alone, or plays a friend who is far away or AFK;
- the flicker happens to the *real* friend, so a Discord alibi doesn't help;
- in the Unmasking it wears the face of a friend who is right there, and copies them live.

---

## 10. Privacy and your data

- **Nothing is learned until a player consents.**
- **Only public chat** is learned. `/msg`, `/tell` and commands are never read.
- **Everything is saved on your server**, in the world folder: `<world>/data/understudy.dat` (chat lines, "come
  here" lines, places, palette, play time, where people have built, the story, the Playbill and settings).
- Dues stores the note, progress, debt, task history and lost-property clue in the world. `/understudy forget me` clears your account and gives you a final clue for outstanding property.
- **Nothing is sent anywhere else.** The data only lives on whatever computer runs the server (your PC, or Aternos if you host there), just like your builds and chests. There's no AI and no website, cloud or external service.
- **Fake chat lines are never signed as the real player**, so they can't be reported to Mojang as that
  player's words.
- `/understudy forget me` and `consent none` delete your data (including "come here" lines), stop any scene of
  you, and replace your name in the Playbill with "someone" (your quoted words are removed too).
- **Everything the mod fakes or changes:**
  - join and leave messages;
  - tab-list entries;
  - chat lines in a player's name;
  - a player-shaped body with their skin;
  - blocks and lights changed on one player's screen only;
  - a few real blocks placed at a player's build site;
  - natural blocks broken or placed by traps (never near anything anyone built, or near spawn);
  - items moved (never deleted) between two players' chests;
  - doors opened at night;
  - "left the game", death and advancement messages shown to one player only;
  - real signs and books in a player's words;
  - a book of a player's **own** learned lines, places and blocks, given only to that player;
  - one player's sleep refused once, or a sleeping player woken up;
  - during the Unmasking, darkness and pressure escalate. In `hurts` and `lethal` the dark also drains health. A blacked-out player’s items move into a nearby chest.
- **Known tells:** `/list` and the server player count show the real number of players, and replayed chat
  doesn't always fit.

---

## 11. Troubleshooting

| Problem | Fix |
|---|---|
| **"Failed to synchronize registry data" / mismatched mods** when joining | Everyone needs the **same** Minecraft version (1.21.1), Fabric, and the same Understudy / Fabric API versions as the server. Delete old Understudy jars. |
| **The copy has a default Steve or Alex skin** | The server is in offline mode (`online-mode=false`). Real skins need `online-mode=true` and real accounts. |
| **"The Understudy hasn't learned where X walks yet"** | X must walk around (on the ground, not flying or riding) while in the cast. On `creator`, about 2 minutes is enough. |
| **"No spot X often visits is loaded and out of sight right now"** | Move 10+ blocks away from X's usual area, but stay within about 160 blocks so the chunks are loaded. |
| **"X is online and with the others right now"** | Automatic Stand-Ins only play friends who are offline, AFK for 3 minutes, 150+ blocks from everyone, or in another dimension. |
| **"No hidden spot 14-32 blocks from …"** (Watch) | Move to open ground; the scene needs a standable spot 14–32 blocks away. |
| **Whisper says "not enough lines"** | That player must allow chat (`consent all`) and type at least 3 (creator) or 10 (standard) public messages. |
| **Trap says "no natural floor…" / "no hollow floor…"** | Stand on natural stone or dirt (not anything built) with a cave 5–14 blocks below, away from anything anyone has built. |
| **Sealed says "no narrow tunnel behind…"** | Walk at least 10 blocks along a narrow tunnel (not a big cave room) first, then cue it within 20 seconds. |
| **Lure says "no place … 30-120 blocks"** | The friend being imitated must have walked around in this dimension; cued lures accept 12–120 blocks. |
| **Nothing scary happens on its own** | Check `/understudy season`: the first 20 minutes of play (standard) are only small signs. Then run `/understudy dread`: it shows each player's phase and when the next thing is due. Traps also need the player to be alone and to have played long enough. |
| **I blacked out and my things are gone** | They're in one of the three chests that appeared near where you woke up. |
| **Stuck in spectator after a hunt (from 0.7)** | Rejoin: 0.8 gives you your old game mode back on join. Or use `/gamemode survival`. |
| **"Unknown or incomplete command"** | Stage-manager commands need operator: `op YourName` in the server window. |
| **The mod seems to do nothing** | Check `/understudy enabled true`, `/understudy intensity creator`, and that someone clicked [Join the cast]. |
| **Something else broke** | Send `server/logs/latest.log` and your game's `logs/latest.log`, plus what you did and saw. |

---

## 12. For developers

**Build** (needs JDK 21):
```bash
./gradlew build          # compiles, runs the tests, builds build/libs/understudy-0.9.1+1.21.1.jar
./gradlew test           # tests only
./gradlew runServer      # dev server in ./run (set online-mode=false in run/server.properties to test offline)
./gradlew runClient --args="--username Sam"   # dev client; open a second one as another name
```

**End-to-end bot tests:** `bot-tests/` boots a real server and two mineflayer bots (Alex and Sam) and checks what
each bot actually received. `node run.js "name,name"` runs only matching tests (see `bot-tests/README.md`).

**Layout:**

| Path | What's there |
|---|---|
| `src/main/java/dev/understudy/UnderstudyMod.java` | Entry point: registration and event wiring |
| `director/Director.java` | Learning, the Stand-In, stages, damage rules, the Spotlight, wiring |
| `director/Unmasking.java` | The Unmasking: heartbeat, pulsing dark, the clone, exposure, drain, blackouts |
| `director/Tension.java` | The tension director: senses each player, picks the scare that fits, runs it |
| `director/Dread.java` | Per-player dread and pacing (quiet → build → peak → silence); no Minecraft types, fully tested |
| `director/Scare.java` / `Situation.java` | Every scare, when it fits (weights by place, stage, danger), and the moment it reads |
| `director/Nightmares.java` | Small per-player scares: steps, knock, chest, torch, hiss, left the game, fake death, notes |
| `director/Apparitions.java` | Behind you (jumpscare) and the follower |
| `director/Insomnia.java` | Bed scares: the body in your bed, waking up |
| `director/SplitCast.java` | Private scenes, including the flicker |
| `director/Contradictions.java` | Split, death lie, false advancement, forgery |
| `director/Traps.java` | Collapse, fake ore, lights out, sealed in; fairness rules and fall protection |
| `director/Lure.java` | Learned-call lures, the beckoning figure, the ambush runner |
| `director/Programme.java` | Title cards, "Previously on", the event log |
| `director/Speech.java` / `speech/` | What a cast member says: line roles, replay ledger, no repeats |
| `director/CallLearner.java` | Learns "come here" lines by watching who walks over |
| `director/Ambience.java` | The footstep echo |
| `director/Mischief.java` | Chest framing and doors during Stand-Ins |
| `director/Stagecraft.java` | Shared rules (natural blocks, bases, alone) and private sounds |
| `director/FakePresence.java` | Fake join/leave messages and tab-list rows |
| `entity/UnderstudyEntity.java` | The body: per-player visibility, true form, costumes |
| `data/` | Save data (`CastMember`, `UnderstudyData`, `Season`, `Bases`, `Danger`, `Intensity`, Playbill) |
| `mixin/` | Tab-list packet accessor; learning from real block placements; per-viewer packets |
| `src/client/java/…` | Renderer (real skin or true form) and fake chat display |
| `src/test/java/…` | JUnit tests: chat lines, save data, seasons, bases, call learning, chest framing, dread pacing, scare rules, the Unmasking's heartbeat and drain |

**Release checklist:**
1. `./gradlew build` passes, including the tests; run the bot tests for what changed.
2. Run the solo test (§5) on a real client.
3. Bump `mod_version` in `gradle.properties`.
4. Upload `build/libs/understudy-<version>+1.21.1.jar` to Modrinth (Fabric, 1.21.1). Fabric API is required.

---

## 13. Roadmap

- [ ] Real-client test pass with friends, and screenshots
- [ ] Publish on Modrinth, then get it accepted on Aternos
- [ ] Tuning from real play sessions (how often, how hard)
- [ ] Singleplayer "cast of one" mode (continuing your builds while you're away)
- [ ] NeoForge build
- [ ] Newer Minecraft versions

---

By Akshay ([@akshaySavanoor](https://github.com/akshaySavanoor)) · [MIT License](LICENSE) · Not an official Minecraft
product. Not approved by or associated with Mojang or Microsoft. Understudy is an original mod and is not affiliated with or based on any other game or mod.
