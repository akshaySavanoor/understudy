# Understudy

A horror mod for friend groups, for Minecraft **1.21.1** on **Fabric**.

With each player's consent, the Understudy learns their part:

- how they type in public chat
- where they walk on the base
- which blocks they build with

Then it plays them **while they're offline**. Their friends see
"Sam joined the game" and Sam in the tab list. They see Sam walking Sam's usual routes and typing
the way Sam types. When the real Sam logs in later, they find blocks in Sam's palette that Sam never
placed.

> "Thanks for finishing the wall." – "I wasn't even on."

## What's in v0.4: the full four-act arc

| Feature | Status |
|---|---|
| Consent "audition" on first join (all / habits only / decline) | ✅ |
| Learns public chat style (word chain from the player's own messages, copies casing and punctuation habits) | ✅ |
| Learns favourite spots (sampled every 2 s) and block palette and build sites | ✅ |
| Stand-In: fake join and leave messages, tab-list row with the real signed skin, a body that walks learned routes, opens doors and holds their favourite block | ✅ |
| Talks in their style and replies when someone says their name or asks a question; its tell is **"line?"** | ✅ |
| Leaves evidence: a few blocks from their palette at a spot they were building | ✅ |
| Bows out ("left the game") if someone gets within 5 blocks or hits it, or if the real player connects | ✅ |
| Playbill: a written book listing every performance (who it played, who saw it, what it said) | ✅ (op command) |
| Stage-manager commands for creators (feedback only visible to you) | ✅ |
| **Split Cast: Watch.** Only one player sees a friend standing 14–32 blocks away, staring at them. Once noticed, it walks off and is gone. It only runs while the real friend is 96+ blocks away or in another dimension. It is silent, so nobody else hears footsteps, and the server never sends it to anyone else. | ✅ |
| **Split Cast: Whisper.** A chat line "from" a friend in their style that only one player receives | ✅ |
| **Split Cast: Evidence.** A block from a friend's palette that exists only on one player's screen. Touch it and it's gone; it fades after 4 min. | ✅ |
| Replies mostly reuse the player's own short lines ("ok", "brb", "ok da"), so they sound right in any language or slang | ✅ |
| **Voice clips** (optional; needs Simple Voice Chat). With a separate opt-in, it keeps up to 16 clips (0.5–4 s) of a player's proximity voice. The Stand-In says 1–2 of them out loud from its body and sometimes answers a question by voice. In Watch scenes, the friend you're staring at may speak to you alone. | ✅ |
| **Split Cast: Voice.** A friend's real voice right behind you, heard by you only, while they're 96+ blocks away | ✅ |
| **Act IV: Curtain.** After 3 / 7 / 12 performances (creator / standard / subtle), the next Stand-In is the finale. The fake friend walks up to the group, types "line?", their name "leaves the game", but the body stays and becomes its **true form**: a blank, faceless, stitched costume body, slightly too tall, holding its script. Darkness falls, a bell tolls, it bows, and everyone gets a **CURTAIN** title and the **Playbill**. Offline cast members get theirs on next join. If everyone is online, the finale plays someone who is *there*, so the group sees two of them. | ✅ |
| **Spotlight** (shapeless: spyglass + glowstone dust + paper; 1-min cooldown). Shine it on a suspect up to 32 blocks away. If it's the Understudy, it's forced into its true form and caught, and it rests twice as long. If it's your real friend, they glow, you hear applause, and the Understudy comes back sooner. | ✅ |
| NeoForge build | planned |

## Commands

Everyone:

- `/understudy consent all|habits|none`: join the cast, or join for habits only (it never speaks as you), or decline
- `/understudy consent voice on|off`: allow or stop voice clips. Off deletes every clip.
- `/understudy status`: what is stored about you
- `/understudy forget me`: delete everything about you and leave the cast

Operators (stage manager):

- `/understudy cue standin <name>`: send the Understudy on as an offline cast member now
- `/understudy cue scene <viewer> <cast> [watch|whisper|evidence|voice]`: show a private scene of `<cast>` to `<viewer>` only
- `/understudy cue curtain <cast>`: run the Act IV finale now
- `/understudy cue end`: stop whatever is running
- `/understudy intensity subtle|standard|creator`: how soon and how often it performs. Use `creator` for filming.
- `/understudy playbill`: get the Playbill book
- `/understudy enabled true|false`: kill switch

## Testing alone

Cued scares may target **yourself**, so one player with one account can test almost everything:
`/understudy cue standin <you>`, `/understudy cue scene <you> <you> watch|whisper|evidence|voice` and
`/understudy cue curtain <you>`. A cued Stand-In of someone who is online shows no fake join message or tab row.
Automatic scares never target an online player's own viewer or play someone who is online.

## How a Stand-In gets chosen

Every 30 seconds, if someone is online, the cooldown has passed and a random roll succeeds, the
Understudy picks an **offline** cast member it has learned enough about. It then appears at one of
their frequent spots: one that is loaded and 20–80 blocks from the nearest player (8–160 blocks
when cued by command). It performs for 2–4 minutes.

| Intensity | Learning needed | Stand-In cooldown / chance | Scene cooldown / chance |
|---|---|---|---|
| subtle | ~40 min of play, 20 lines | 2 h / 1.5% | 45 min / 3% |
| standard | ~20 min of play, 10 lines | 40 min / 4% | 15 min / 8% |
| creator | ~2 min of play, 3 lines | 5 min / 25% | 2 min / 35% |

Split Cast scenes need 2+ players online and run only when no Stand-In is on. Every scene is logged in the Playbill as "only <viewer> saw it".

## Voice and languages

- **Voice** comes from the **Simple Voice Chat** mod, because vanilla Minecraft has no voice. Everyone installs it. On
  Aternos, set `port = -1` in its server config. Players who allow voice have short clips kept in
  `<world>/understudy/voice/`, as the same compressed audio voice chat already sends. Group calls and whispers are
  never kept. There is no speech recognition, AI or translation, so it works in any language. Each player has an
  **Understudy** volume slider in the voice chat settings. Without Simple Voice Chat, everything else still works.
- **Chat in any language.** The learner doesn't know any language. It only recombines words that player actually
  typed: Kannada, Hindi, Hinglish/Kanglish in English letters, shortcuts like `wru`/`brb`, emojis, and
  Unicode scripts. Languages without spaces (Chinese, Japanese) just replay whole lines.

## Privacy

- Nothing is recorded until a player consents. Declining or `/understudy forget me` deletes everything.
- Only **public chat** is read. `/msg`, `/tell` and other commands are never read.
- All data lives in `<world>/data/understudy.dat`. Nothing is uploaded, and there is no AI or external API.
- Fake chat lines are drawn by the client mod. They are never signed as the real player, so they can't be
  reported to Mojang as that player's words.
- Known tells: `/list` and the server list show the real online count, and the fake player has no ping in
  F3 network stats.

## Building

Requires Java 21.

```bash
JAVA_HOME=/path/to/jdk-21 ./gradlew build
# jar: build/libs/understudy-0.1.0+1.21.1.jar
```

Test in dev: `./gradlew runServer` plus `./gradlew runClient`. For real skins you need an
**online-mode** server and real accounts. Offline mode shows default skins.

## Playing

Every player and the server need: Fabric Loader ≥ 0.16, Fabric API, and this jar.

- **Locally or on LAN:** drop the jars in `mods/`.
- **On Aternos:** Aternos only installs mods from CurseForge or Modrinth. Publish the mod there first
  (on CurseForge, turn third-party distribution on), then suggest it in Aternos's "Missing something?"
  box. Aternos reviews suggestions by hand, which takes days to weeks, so film on LAN meanwhile.
