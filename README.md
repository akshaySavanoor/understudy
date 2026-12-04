# Understudy

**A Minecraft horror mod that learns your friends, then plays them while they're away.**

Minecraft Java **1.21.1** · **Fabric** · optional **Simple Voice Chat** · version 0.1.0 (alpha)

> You log in to your shared base. *"Sam joined the game."* Sam walks to the farm the way Sam always does,
> types "ok da" the way Sam always types, adds a few planks to the wall, and logs off.
> Later the real Sam logs in.
> "Thanks for finishing the wall." – "…I wasn't even on."

---

## Contents

1. [How it works](#1-how-it-works)
2. [Requirements](#2-requirements)
3. [Install (every player)](#3-install-every-player)
4. [Host a server](#4-host-a-server)
5. [Test it alone (solo)](#5-test-it-alone-solo)
6. [Test it with friends](#6-test-it-with-friends)
7. [Commands](#7-commands)
8. [Intensity and timing](#8-intensity-and-timing)
9. [Voice and languages](#9-voice-and-languages)
10. [Privacy and your data](#10-privacy-and-your-data)
11. [Troubleshooting](#11-troubleshooting)
12. [For developers](#12-for-developers)
13. [Roadmap](#13-roadmap)

---

## 1. How it works

In theatre, an **understudy** learns an actor's part by watching them, then performs it when the actor is
absent. This mod does that to your friend group.

### Consent first: the "audition"
On first join every player gets a chat prompt:

| Button | Meaning |
|---|---|
| **[Join the cast]** | It may learn your chat style and your habits |
| **[Habits only]** | It may look and move like you, but **never speaks as you** |
| **[Allow voice]** | A separate opt-in: it may keep short clips of your voice (needs Simple Voice Chat) |
| **[Decline]** | It never learns from you and never plays you |

Nothing is recorded until a player says yes. `/understudy forget me` deletes everything at any time.

### What it learns

| What | How |
|---|---|
| **How you type** | It stores your **public** chat lines and later recombines **your own words**, copying your habits (all lowercase, no full stops). It doesn't know any language, so Kannada, Hindi, Hinglish, `wru`, `ok da` all work. |
| **Where you go** | Every 2 seconds it notes where you're standing, which gives it your favourite spots and routes. |
| **What you build with** | The blocks you actually place, and where you were building. |
| **Your voice** (optional) | Up to 16 short clips (0.5–4 s) of normal proximity voice. Group calls and whispers are never kept. |

### The four acts

**Act I – Rehearsal.** It learns silently.

**Act II – Stand-In.** While a friend is **offline** and someone else is on the base:
- "**Sam joined the game**", and Sam appears in the **tab list with Sam's real skin**.
- "Sam" walks Sam's usual spots, opens doors and holds Sam's favourite block.
- It types 1–2 lines in Sam's style, and may say a clip in Sam's real voice.
- Ask "sam?" in chat and it may answer (sometimes out loud). When it has nothing to say it types **"line?"**,
  theatre slang for a forgotten line. That's its tell.
- It leaves a few blocks from Sam's palette at Sam's build spot, then "**Sam left the game**".
- If you get within 5 blocks or hit it, it logs off immediately.
- If the real Sam connects mid-performance, the fake logs off first, so it looks like a reconnect.

**Act III – Split Cast.** Everyone is online, but **only one player** sees or hears each scene:

| Scene | What one player experiences | What everyone else sees |
|---|---|---|
| **Watch** | "Sam" standing 14–32 blocks away, staring. Once noticed, it walks off and is gone. | Nothing. The body is never sent to them and makes no sound. |
| **Whisper** | A chat line from Sam that only they received | Nothing, including Sam |
| **Evidence** | A block from Sam's palette that exists only on their screen. Click it and it's gone; it fades after 4 min. | Nothing. The real world never changed. |
| **Voice** | Sam's real voice right behind them | Nothing |

Watch and Voice only run while the real Sam is 96+ blocks away or in another dimension, and a Watch ends at once
if the real Sam comes within 48 blocks. Everyone ends up with a different story.

**Act IV – Curtain.** After enough performances (3 / 7 / 12 on creator / standard / subtle), the next Stand-In
is the finale:
1. Fake Sam stops pretending and walks straight up to the group.
2. It types **"line?"**, and "Sam left the game" appears, but **the body stays**.
3. It becomes its **true form**: a blank, faceless, stitched costume body, slightly too tall, holding its script.
4. Darkness falls, a bell tolls, it **bows**, and chat says "The Understudy takes a bow."
5. Everyone sees **CURTAIN** ("Thank you for rehearsing with me") and gets the **Playbill**: a book listing every
   performance (who it played, who saw it, what it said). Offline cast members get theirs on their next join.
6. If everyone is online, the finale plays someone who is *there*, so the group sees **two of them**.

### The Spotlight (counterplay)
Craft: **spyglass + glowstone dust + paper** (shapeless), or find it in the Tools creative tab. Right-click
it at a suspect up to 32 blocks away. It has a 1-minute cooldown.

| Target | Result |
|---|---|
| **The Understudy** | It's forced into its true form, caught, and rests twice as long before performing again. |
| **Your real friend** | They glow for 10 s, you hear distant clapping, and the Understudy comes back sooner. |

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
   - `understudy-0.1.0+1.21.1.jar`
   - `fabric-api-…+1.21.1.jar`
   - `voicechat-fabric-1.21.1-….jar` (optional, for voice)

   | System | Mods folder |
   |---|---|
   | Windows | Press **Win+R**, type `%appdata%\.minecraft\mods` |
   | Mac | Finder → Go → Go to Folder → `~/Library/Application Support/minecraft/mods` |
   | Linux | `~/.minecraft/mods` |

5. Start the game with the **fabric-loader-1.21.1** profile. A microphone icon in game means voice chat is
   loaded; the default push-to-talk key is **V**.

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
game window**. Automatic scares never do this; they only target friends.

**Setup:** host locally (§4A), join `localhost`, click **[Join the cast]** and **[Allow voice]**, then in the
server window type `op YourName` and `understudy intensity creator`. Replace `YourName` with your Minecraft name
below.

| ✔ | Step | What you should see |
|---|---|---|
| ☐ | **1. Teach it you.** Type 3+ chat messages your normal way, place some blocks of **one type**, walk around that area for about 2 minutes, and hold **V** to say a few short things. Then run `/understudy status`. | Status shows your chat lines, places, block types and voice clips. |
| ☐ | **2. Stand-In.** Walk about 15 blocks away from that area, then run `/understudy cue standin YourName`. | A copy of you appears at one of your spots, walks your routes, holds your block, types 1–2 lines like you, and may talk in your voice. Type `YourName?` in chat and it may answer. Walk right up to it and it disappears. |
| ☐ | **3a. Watch.** `/understudy cue scene YourName YourName watch` | "You", 14–32 blocks away, staring at you. Look at it for about 3 s and it walks out of sight, then it's gone. |
| ☐ | **3b. Whisper.** `/understudy cue scene YourName YourName whisper` | A chat line from "you" that you never typed. |
| ☐ | **3c. Evidence.** `/understudy cue scene YourName YourName evidence` | A block near you, from your palette. Click it and it vanishes; it was never real. |
| ☐ | **3d. Voice.** `/understudy cue scene YourName YourName voice` | Your own voice from right behind you. |
| ☐ | **4. Spotlight.** `/give @s understudy:spotlight`, repeat step 2, then right-click the Spotlight at the copy. | It turns into the blank stitched figure, then leaves. |
| ☐ | **5. Finale.** `/understudy cue curtain YourName` | The copy walks up to you and types "line?", then becomes the true form. Darkness, a bell, a bow, **CURTAIN** on screen, and the Playbill appears in your inventory. |
| ☐ | **6. Playbill.** `/understudy playbill` | A book listing everything it did. |
| ☐ | **7. Privacy.** `/understudy forget me`, then `/understudy status` | "You are not in the cast. Nothing about you is recorded." |

**What solo mode can't show:**
- the fake "joined the game" message and tab-list entry (that needs the copied friend to be offline);
- a wrong Spotlight accusation (that needs a second real player).

---

## 6. Test it with friends

Two players, here called **Sam** and **Alex** (Alex is the operator). Use `understudy intensity creator`.

| ✔ | Step | Expected |
|---|---|---|
| ☐ | Both click **[Join the cast]** and **[Allow voice]**. | |
| ☐ | **Sam** chats 3+ lines, places blocks, walks one area for about 2 min, talks a little, then **leaves the server**. | |
| ☐ | **Alex**: `/understudy cue standin Sam` | "Sam joined the game", Sam in the tab list with Sam's real skin, walking Sam's spots, typing like Sam. Walk up to it and "Sam left the game". |
| ☐ | Sam rejoins and walks **100+ blocks away**. Alex runs `/understudy cue scene Alex Sam watch`, then the same with `whisper`, `evidence` and `voice`. | Only Alex sees or hears each one. **Sam confirms they saw nothing.** |
| ☐ | Alex gets a Spotlight and aims it at the **real** Sam. | Sam glows, and Alex hears clapping. |
| ☐ | Sam leaves again. Alex runs `/understudy cue curtain Sam`. | Full finale. Sam gets the Playbill on their next join. |
| ☐ | Leave it on `standard` for a normal play session without cues. | Things happen by themselves. |

---

## 7. Commands

**Everyone**

| Command | What it does |
|---|---|
| `/understudy consent all` | Join the cast (chat style and habits) |
| `/understudy consent habits` | Join for habits only. Your stored chat lines are deleted, and it never speaks as you. |
| `/understudy consent none` | Decline. Everything about you is deleted, and it never plays you. |
| `/understudy consent voice on` / `off` | Allow voice clips. `off` deletes every clip. |
| `/understudy status` | What is stored about you |
| `/understudy forget me` | Delete everything about you, remove your name from the Playbill, and leave the cast |

**Operators ("stage manager")**: the replies are visible only to you, so friends don't know you cued anything.

| Command | What it does |
|---|---|
| `/understudy cue standin <name>` | Play `<name>` now. Normally they're offline; cueing yourself or an online friend works without the fake join or tab row. |
| `/understudy cue scene <viewer> <name> [watch\|whisper\|evidence\|voice]` | A private scene of `<name>` for `<viewer>` only. Leave out the kind to pick one that fits. |
| `/understudy cue curtain <name>` | Run the Act IV finale now |
| `/understudy cue end` | Stop whatever is running |
| `/understudy intensity subtle\|standard\|creator` | How soon and how often it performs |
| `/understudy playbill` | Get the Playbill |
| `/understudy enabled true\|false` | Kill switch (also stops voice recording) |

---

## 8. Intensity and timing

Every 30 seconds it may start something if the cooldown has passed and a random roll succeeds.

| Intensity | Learning needed before a Stand-In | Stand-In cooldown / chance | Scene cooldown / chance | Finale after |
|---|---|---|---|---|
| `subtle` | ~40 min of play, 20 chat lines | 2 h / 1.5% | 45 min / 3% | 12 performances |
| `standard` (default) | ~20 min of play, 10 chat lines | 40 min / 4% | 15 min / 8% | 7 performances |
| `creator` | ~2 min of play, 3 chat lines | 5 min / 25% | 2 min / 35% | 3 performances |

- A Stand-In appears at one of the friend's frequent spots that is loaded and 20–80 blocks from the nearest
  player (8–160 when cued), and lasts 2–4 minutes (a finale 1–1.5 min).
- Split Cast scenes need 2+ players online and never run during a Stand-In.
- Catching the Understudy with the Spotlight doubles its rest. A wrong accusation shortens it.
- Use `creator` for filming and testing, and `subtle` for a long series where it should feel rare.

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

**Chat in any language.** The learner doesn't understand language; it only recombines words that player typed:
- Kannada or Hindi script, and Hinglish or Kanglish in English letters;
- shortcuts like `wru`, `brb`, `ok da`, and emojis.

Replies mostly reuse the player's own short lines ("ok", "wait", "brb"), so they sound natural. Languages
without spaces (Chinese, Japanese) replay whole lines.

---

## 10. Privacy and your data

- **Nothing is recorded until a player consents.** Voice is a separate opt-in.
- **Only public chat** is learned. `/msg`, `/tell` and commands are never read.
- **Everything is saved on your server**, in the world folder:
  - `<world>/data/understudy.dat`: chat lines, places, palette, the Playbill and settings
  - `<world>/understudy/voice/<player-uuid>.clips`: voice clips
- **Nothing is sent anywhere else.** The data only lives on whatever computer runs the server (your PC, or Aternos if you host there), just like your builds and chests. There's no AI, no voice cloning and no website, cloud or external service.
- **Fake chat lines are never signed as the real player**, so they can't be reported to Mojang as that
  player's words.
- `/understudy forget me` and `consent none` delete your data, stop any scene of you, and replace your name in
  the Playbill with "someone" (your quoted words are removed too).
- **Everything the mod fakes:**
  - join and leave messages;
  - tab-list entries;
  - chat lines in a player's name;
  - a player-shaped body with their skin;
  - replayed voice clips;
  - blocks visible to one player only;
  - a few real blocks placed at a player's build site.
- **Known tells:** `/list` and the server player count show the real number of players, and recombined chat
  doesn't always make sense.

---

## 11. Troubleshooting

| Problem | Fix |
|---|---|
| **"Failed to synchronize registry data" / mismatched mods** when joining | Everyone needs the **same** Minecraft version (1.21.1), Fabric, and the same Understudy / Fabric API / Voice Chat versions as the server. |
| **The copy has a default Steve or Alex skin** | The server is in offline mode (`online-mode=false`). Real skins need `online-mode=true` and real accounts. |
| **"The Understudy hasn't learned where X walks yet"** | X must walk around (on the ground, not flying or riding) while in the cast. On `creator`, about 2 minutes is enough. |
| **"No spot X often visits is loaded and out of sight right now"** | Move 10+ blocks away from X's usual area, but stay within about 160 blocks so the chunks are loaded. |
| **"No hidden spot 14-32 blocks from …"** (Watch) | Move to open ground; the scene needs a standable spot 14–32 blocks away. |
| **Whisper says "not enough lines"** | That player must allow chat (`consent all`) and type at least 3 (creator) or 10 (standard) public messages. |
| **Evidence says "no building palette yet"** | That player must place some blocks while in the cast. |
| **No voice at all** | Everyone needs Simple Voice Chat. On Aternos set `port = -1`. On your own PC, allow Java through the firewall. Run `/understudy status` to check the clip count. |
| **"Unknown or incomplete command"** | Stage-manager commands need operator: `op YourName` in the server window. |
| **The mod seems to do nothing** | Check `/understudy enabled true` and `/understudy intensity creator`, and that someone clicked [Join the cast]. |
| **Something else broke** | Send `server/logs/latest.log` and your game's `logs/latest.log`, plus what you did and saw. |

---

## 12. For developers

**Build** (needs JDK 21):
```bash
./gradlew build          # compiles, runs the tests, builds build/libs/understudy-0.1.0+1.21.1.jar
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
| `director/Director.java` | Learning, the Stand-In (Act II), the reveal and Curtain (Act IV), the Spotlight |
| `director/SplitCast.java` | Act III private scenes |
| `director/ChatStyle.java` | Per-player word-chain chat style (no AI) |
| `director/FakePresence.java` | Fake join/leave messages and tab-list rows |
| `entity/UnderstudyEntity.java` | The body: per-player visibility, true form |
| `data/` | Save data (`CastMember`, `UnderstudyData`, Playbill) |
| `voice/` | Voice clip store and the optional Simple Voice Chat plugin (`voice/svc`) |
| `mixin/` | Tab-list packet accessor; learning from real block placements |
| `src/client/java/…` | Renderer (real skin or true form) and fake chat display |
| `src/test/java/…` | JUnit tests: chat style, voice store, save data, forget/anonymise |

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
- [ ] Singleplayer "cast of one" mode (continuing your builds while you're away)
- [ ] NeoForge build
- [ ] Newer Minecraft versions (26.x)

---

MIT License · Understudy is an original mod and is not affiliated with or based on any other game or mod.
