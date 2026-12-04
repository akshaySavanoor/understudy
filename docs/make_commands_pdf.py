"""Builds the Understudy command guide PDF for players who are testing the mod."""
import sys
from reportlab.lib import colors
from reportlab.lib.enums import TA_CENTER
from reportlab.lib.pagesizes import A4
from reportlab.lib.styles import ParagraphStyle, getSampleStyleSheet
from reportlab.lib.units import mm
from reportlab.platypus import (KeepTogether, PageBreak, Paragraph, SimpleDocTemplate, Spacer, Table,
                                TableStyle)

OUT = sys.argv[1]
RED = colors.HexColor('#8B1A1A')
INK = colors.HexColor('#1F1F1F')
GREY = colors.HexColor('#5A5A5A')
LINE = colors.HexColor('#D9D4CC')
ZEBRA = colors.HexColor('#F7F4EF')
CODE_BG = colors.HexColor('#EFEAE2')

ss = getSampleStyleSheet()
H_TITLE = ParagraphStyle('t', parent=ss['Title'], fontName='Helvetica-Bold', fontSize=26, textColor=RED, spaceAfter=4)
H_SUB = ParagraphStyle('s', parent=ss['Normal'], fontName='Helvetica', fontSize=11.5, textColor=GREY, alignment=TA_CENTER,
                       spaceAfter=14)
H1 = ParagraphStyle('h1', parent=ss['Heading1'], fontName='Helvetica-Bold', fontSize=16, textColor=RED, spaceBefore=10,
                    spaceAfter=4)
H2 = ParagraphStyle('h2', parent=ss['Heading2'], fontName='Helvetica-Bold', fontSize=12.5, textColor=INK, spaceBefore=8,
                    spaceAfter=3)
BODY = ParagraphStyle('b', parent=ss['Normal'], fontName='Helvetica', fontSize=9.6, leading=13.2, textColor=INK,
                      spaceAfter=5)
NOTE = ParagraphStyle('n', parent=BODY, fontSize=8.8, leading=12, textColor=GREY)
CELL = ParagraphStyle('c', parent=BODY, fontSize=8.9, leading=11.8, spaceAfter=0)
CMD = ParagraphStyle('cmd', parent=CELL, fontName='Courier-Bold', fontSize=8.6, leading=11.2, textColor=RED)
HEAD = ParagraphStyle('hd', parent=CELL, fontName='Helvetica-Bold', textColor=colors.white)
BOX = ParagraphStyle('box', parent=BODY, fontSize=9.2, leading=12.6, spaceAfter=0)


def esc(s):
    return s.replace('&', '&amp;').replace('<', '&lt;').replace('>', '&gt;')


def code(s):
    return f'<font name="Courier-Bold" color="#8B1A1A">{esc(s)}</font>'


def table(rows, widths, header=('Command', 'What it does', "What you'll see")):
    data = [[Paragraph(h, HEAD) for h in header]]
    for r in rows:
        data.append([Paragraph(esc(r[0]), CMD)] + [Paragraph(x, CELL) for x in r[1:]])
    t = Table(data, colWidths=widths, repeatRows=1)
    style = [
        ('BACKGROUND', (0, 0), (-1, 0), RED),
        ('VALIGN', (0, 0), (-1, -1), 'TOP'),
        ('LINEBELOW', (0, 0), (-1, -1), 0.4, LINE),
        ('TOPPADDING', (0, 0), (-1, -1), 4),
        ('BOTTOMPADDING', (0, 0), (-1, -1), 5),
        ('LEFTPADDING', (0, 0), (-1, -1), 5),
        ('RIGHTPADDING', (0, 0), (-1, -1), 5),
    ]
    for i in range(1, len(data)):
        if i % 2 == 0:
            style.append(('BACKGROUND', (0, i), (-1, i), ZEBRA))
    t.setStyle(TableStyle(style))
    return t


def box(text):
    t = Table([[Paragraph(text, BOX)]], colWidths=[180 * mm])
    t.setStyle(TableStyle([('BACKGROUND', (0, 0), (-1, -1), CODE_BG), ('LEFTPADDING', (0, 0), (-1, -1), 8),
                           ('RIGHTPADDING', (0, 0), (-1, -1), 8), ('TOPPADDING', (0, 0), (-1, -1), 6),
                           ('BOTTOMPADDING', (0, 0), (-1, -1), 7), ('LINEBEFORE', (0, 0), (0, -1), 3, RED)]))
    return t


W3 = [52 * mm, 66 * mm, 62 * mm]
W2 = [46 * mm, 134 * mm]

s = []
s.append(Paragraph('UNDERSTUDY', H_TITLE))
s.append(Paragraph('Command guide for testers  |  version 0.7  |  Minecraft Java 1.21.1 (Fabric)', H_SUB))

s.append(Paragraph('How to use this guide', H1))
s.append(Paragraph(
    'Every command starts with ' + code('/understudy') + '. Open chat with <b>T</b>, type the command, press <b>Enter</b>. '
    'Press <b>Tab</b> while typing to see the options Minecraft suggests.', BODY))
s.append(Paragraph(
    'Words in angle brackets are things you fill in: ' + code('<player>') + ' and ' + code('<name>') + ' mean a player\'s '
    'Minecraft name (for example <b>Alex</b> or <b>Sam</b>). Words in square brackets, like ' + code('[kind]') + ', are '
    'optional. A bar, like ' + code('on|off') + ', means "pick one".', BODY))
s.append(box(
    '<b>Two kinds of commands.</b> <b>Everyone</b> commands (section 1) work for any player. <b>Stage manager</b> commands '
    '(sections 2-4) need operator rights: the host types <font name="Courier-Bold">op YourName</font> in the server '
    'console once. A stage manager\'s replies are only shown to them, so friends never know a scare was cued.'))
s.append(Spacer(1, 8))
s.append(Paragraph('The examples use two players: <b>Alex</b> (the one being scared) and <b>Sam</b> (the friend). '
                   'Testing alone? Use your own name for both: the Understudy can play you to yourself.', NOTE))

# ---------------------------------------------------------------- 1. everyone
s.append(Paragraph('1. Commands for everyone', H1))
s.append(Paragraph('Joining the cast', H2))
s.append(Paragraph('The first time you join, you\'re asked whether the Understudy may learn from you. Nothing is '
                   'recorded until you say yes, and you can change your mind at any time.', BODY))
s.append(table([
    ('/understudy consent all', 'Join the cast. It learns how you chat, where you go, what you build with and how you move, '
     'so it can pretend to be you.', '"You joined the cast." From now on it can play you while you\'re away.'),
    ('/understudy consent habits', 'Join, but only for habits (places, blocks, movement). It never types as you. Your saved '
     'chat lines are deleted.', 'It can still look and walk like you, but stays silent.'),
    ('/understudy consent none', 'Say no. Everything it learned about you is deleted and it never plays you.', 'You\'re out '
     'of the cast. Scares can still happen to you.'),
    ('/understudy consent voice on', 'Allow short voice clips (needs Simple Voice Chat). It keeps a few seconds of your '
     'normal talking to replay later.', 'Your friends may hear "you" when you\'re not there.'),
    ('/understudy consent voice self', 'Keep voice clips, but only ever play them back to <b>you</b>.', 'Only you will hear '
     'your own voice. Nobody else will.'),
    ('/understudy consent voice off', 'Stop voice and delete every clip of you.', 'No more voice clips of you.'),
    ('/understudy status', 'Shows what is stored about you.', 'A list: chat lines, places, blocks, voice clips.'),
    ('/understudy forget me', 'Deletes everything about you and removes your name from the Playbill.', '"Nothing about you '
     'is recorded."'),
], W3))

s.append(Paragraph('Cue cards (secret challenges)', H2))
s.append(Paragraph('Some nights the Understudy secretly gives one player a challenge, written from what everyone is doing '
                   'at that moment. Pull it off without being seen and you get a real reward. Get caught and you\'re its '
                   'next target.', BODY))
s.append(table([
    ('/understudy card', 'Opens your current cue card again, in case you closed it.', 'The card: your task, the rules, the '
     'time left and the reward.'),
    ('/understudy card choose <name>', 'Only after a reward called "Director\'s choice": pick who the Understudy goes after '
     'next. Clicking a name in chat does the same.', '"So be it." That friend\'s next big scare comes soon.'),
    ('/understudy cues off', 'You won\'t get cue cards any more. Nobody else is told.', 'You still see the same "watch for '
     'your cue" line, so nobody can tell.'),
    ('/understudy cues on', 'You can get cue cards again.', '"You may get cues."'),
], W3))

# ---------------------------------------------------------------- 2. stage manager: scares
s.append(Paragraph('2. Stage manager: make something happen now', H1))
s.append(Paragraph('These skip all waiting and luck, so you can test a scare on the spot. Normally the mod picks the moment '
                   'itself. ' + code('<target>') + ' is the player who gets scared; ' + code('<name>') + ' is the friend '
                   'it pretends to be.', BODY))
s.append(table([
    ('/understudy cue haunt <target> <scare>', 'Any single scare, right now, only for the target. The full list of scares is '
     'on the next pages.', 'Depends on the scare. Friends standing nearby see nothing.'),
    ('/understudy cue standin <name>', 'The Understudy plays <b>&lt;name&gt;</b>, who should be offline.', '"Sam joined the '
     'game", Sam in the player list with Sam\'s skin, walking Sam\'s places and typing like Sam. Walk up to it: "Sam left '
     'the game".'),
    ('/understudy cue scene <target> <name> [kind]', 'A private scene of <b>&lt;name&gt;</b> for the target. Kinds: '
     '<b>watch</b>, <b>whisper</b>, <b>evidence</b>, <b>voice</b>, <b>flicker</b>, <b>mirror</b> (explained in the scare list). '
     'Leave out the kind and it picks one.', 'Only the target sees or hears it.'),
    ('/understudy cue lure <target> <name>', '<b>&lt;name&gt;</b> calls the target over using a learned "come here" line, '
     'their voice or mining noises. Needs danger on.', 'Go there: "Sam" waves you on and walks away... then an ambush.'),
    ('/understudy cue trap <target> <kind>', 'A trap. Kinds: <b>collapse</b>, <b>ore</b>, <b>lightsout</b>, <b>sealed</b>. '
     'Needs danger on (except lightsout).', 'See the scare list.'),
    ('/understudy cue echo <target>', 'For a while, the target\'s footsteps repeat a beat late behind them.', 'Walk, stop, '
     'and hear one more step.'),
    ('/understudy cue bed <target> <kind>', 'Ruins their night. Kinds below. <b>steal</b> happens now; the others happen the '
     'next time they try to sleep at night.', 'See "Nights" below.'),
    ('/understudy cue dare <player> [kind]', 'Gives <b>&lt;player&gt;</b> a secret cue card now. Leave out the kind and it '
     'picks one that fits the moment. Needs a second player online.', 'A card opens on their screen only. Kinds are in '
     'section 3.'),
    ('/understudy cue comedy <target>', 'The laugh after the scream.', 'The target sees themselves take a bow far away with '
     'applause, or a friend sees a second copy of the target dancing behind their back.'),
    ('/understudy cue curtain <name>', 'Starts the finale: the hunt, with the Understudy dressed as <b>&lt;name&gt;</b>.',
     '"OFF BOOK", night, a heartbeat, everyone gets a Spotlight. Hit it with the Spotlight 3 times to win.'),
    ('/understudy cue end', 'Stops everything that\'s running: stand-in, scenes, hunt, private scenes and cue cards.',
     '"Curtain."'),
], W3))

s.append(Paragraph('The scare list (for cue haunt)', H2))
s.append(Paragraph('Type the word in the first column after ' + code('/understudy cue haunt Alex') + '. Scares marked '
                   '<b>[danger]</b> need ' + code('/understudy danger hurts') + ' or ' + code('lethal') + '. Scares marked '
                   '<b>[2 players]</b> need a friend online.', BODY))
s.append(Paragraph('Small wrong things', H2))
s.append(table([
    ('steps', 'Footsteps walk up behind you. Nobody is there.'),
    ('knock', 'At your base at night, near a wooden door: three knocks. Sometimes the door opens, only for you.'),
    ('chest', 'A chest near you opens and shuts by itself.'),
    ('torch', 'The torches in front of you stutter.'),
    ('hiss', 'A creeper hiss right behind you. No creeper.'),
    ('touch', 'You flinch as if something hit you. No damage.'),
    ('fumble  [danger]', 'Two items in your hotbar swap places.'),
    ('echo', 'Your footsteps repeat a beat late, behind you.'),
    ('whisper', 'A chat message from a friend (or from "you") that they never typed. Only you see it.'),
    ('evidence', 'A block in someone\'s building style appears near you, only for you. Touch it and it\'s gone.'),
    ('voice', 'A friend\'s real recorded voice, from right behind you. Needs Simple Voice Chat and voice consent.'),
    ('notes', 'A book called "Rehearsal notes" with your own chat lines, places and blocks. If your inventory is full it '
     'opens on your screen instead.'),
    ('left-game  [2 players]', 'You read "Sam left the game". Sam never left.'),
    ('fake-death  [2 players]', 'Only you read that Sam died, and Sam\'s body is lying nearby. Sam is fine.'),
    ('advancement  [2 players]', 'Only you read "Sam has made the advancement [...]" for something Sam never did.'),
    ('compass  [2 players]', 'A compass named "Sam" appears in your inventory, pointing somewhere nobody goes. Follow it: a '
     'sign in Sam\'s words is waiting.'),
    ('forgery  [2 players]', 'A real sign near you, or a book signed by Sam in a chest you use, in Sam\'s own words. Anyone '
     'can read it. Sam never wrote it.'),
], W2, header=('Scare', 'What happens')))
s.append(Paragraph('Big scares', H2))
s.append(table([
    ('watch', 'A figure 14-32 blocks away, staring at you. Look at it for a few seconds and it walks out of sight.'),
    ('mirror', 'You, standing at one of your usual spots, staring back at you.'),
    ('flicker  [2 players]', 'Look at your real friend: for a second they turn into a faceless figure. Only you see it.'),
    ('split  [2 players]', 'Stand next to Sam. Sam is also over there, waving at you. The Sam beside you sees nothing.'),
    ('behind-you', 'Best somewhere dark. Breathing behind you. Turn around: a scream, darkness, its face in yours. No damage.'),
    ('follower', 'Walk 15+ blocks first. Something follows your exact path. Every time you look away, it\'s closer.'),
    ('lights-out', 'The torches around you go out one by one, only for you. They come back after about a minute.'),
    ('lure  [danger]', 'A friend calls you over. Go there and it\'s an ambush.'),
    ('collapse  [danger]', 'Stand on stone over a cave. Cracks, then the floor drops. In round 1 the fall leaves you at one '
     'heart; it never kills.'),
    ('ore  [danger]', 'Diamond ore appears in a wall near a cave. Walk up to it (or start mining it) and the floor gives way.'),
    ('sealed  [danger]', 'Walk 10+ blocks down a narrow tunnel first. The tunnel behind you fills with stone and the lights go '
     'out.'),
], W2, header=('Scare', 'What happens')))

s.append(Paragraph('Nights (for cue bed)', H2))
s.append(table([
    ('occupied', 'Try to sleep at night: "This bed is occupied", and someone wearing your face is lying in it. Look away and '
     'it\'s gone. Break the bed while it\'s lying there and it sits up and stares at you.'),
    ('monsters', '"You may not rest now; there are monsters nearby." There aren\'t. Then something knocks.'),
    ('wake', 'You fall asleep, and wake up with it standing at the foot of your bed.'),
    ('steal', 'Your bed disappears right now and ends up in a chest nearby. It\'s moved, never deleted. The Playbill says '
     'where it went.'),
], W2, header=('Kind', 'What happens')))

# ---------------------------------------------------------------- 3. cue cards
s.append(Paragraph('3. Cue card challenges (for cue dare)', H1))
s.append(Paragraph('A cue card is a secret challenge. The mod only writes one that fits what\'s going on (for example, it '
                   'won\'t ask you to follow a friend who is standing still). Cards are hard on purpose, they have a timer, '
                   'and the server checks whether you really did it. "Seen" means the other player was looking right at '
                   'you with nothing in between.', BODY))
s.append(table([
    ('shadow', 'Follow a friend who just set off: stay 8-24 blocks behind them for 60 seconds in total.', 'They look at you '
     'from closer than 32 blocks.'),
    ('greeting', 'Crouch 4 times within 5 blocks of a friend while they watch you, then vanish: be 24+ blocks away and out of '
     'sight within 15 seconds. Say nothing.', 'You don\'t get away in time.'),
    ('stare', 'Stand completely still 10-30 blocks from a friend for 10 seconds (they must look at you for 2), then get out '
     'of their sight within 10 seconds.', 'They watch you leave.'),
    ('touch', 'Hit a friend once while they\'re facing away, then stay out of their sight for 20 seconds.', 'They were facing '
     'you, or they turn and see you.'),
    ('lure', 'Get a friend within 4 blocks of a place you know and they\'ve never been (coordinates on the card), within 8 '
     'minutes. Don\'t tell them why.', 'Time runs out.'),
    ('isolate', 'Get a friend underground with nobody (you included) within 48 blocks of them for 45 seconds. Then the '
     'Understudy comes for them.', 'Time runs out.'),
    ('forgery', 'Frame a friend: place 6 of their favourite block where another friend often goes. Nobody may see you place '
     'a single one.', 'Anyone sees you placing one.'),
], [24 * mm, 104 * mm, 52 * mm], header=('Kind', 'Your task', 'Blown if...')))
s.append(Spacer(1, 8))
s.append(table([
    ('Performed', '"Bravo." Diamonds, ender pearls, a golden apple or a totem of undying (harder cards pay more), plus XP. '
     'Then one favour: its next big scare skips you, <b>or</b> you choose who it goes after next, <b>or</b> it tells you a '
     'secret. If your inventory is full, the reward waits until there\'s room. It is never dropped.'),
    ('Blown', '"Cue blown." The Understudy takes your part: you\'re its next target, and soon.'),
    ('Caught', 'A friend shines the Spotlight on you mid-challenge: "CAUGHT IN THE ACT" for both of you. The card is over.'),
    ('At dawn', 'Everyone sees only a count ("Last night: 1 cue performed, 1 blown"). Names go in the Playbill.'),
], [30 * mm, 150 * mm], header=('Result', 'What happens')))

# ---------------------------------------------------------------- 4. settings
s.append(Paragraph('4. Stage manager: settings and information', H1))
s.append(table([
    ('/understudy intensity <level>', '<b>subtle</b> (rare and slow), <b>standard</b> (normal play, over days) or '
     '<b>creator</b> (fast, for testing and filming).', 'Use creator while testing. Put it back to standard after.'),
    ('/understudy danger <level>', '<b>off</b> = creepy only, nothing hurts. <b>hurts</b> = traps and the hunt can hurt but '
     'never kill. <b>lethal</b> = the real thing (default).', 'Traps and lures only work with hurts or lethal.'),
    ('/understudy dread [player]', 'Shows each player\'s hidden fear level (0-100) and what the mod plans next.', 'Only you '
     'see it.'),
    ('/understudy season', 'Shows the story so far: round, stage, wins, losses, how angry it is, and when the finale is due.',
     ''),
    ('/understudy playbill', 'Gives you the Playbill: a book of everything the Understudy did, who saw it, and the awards '
     'page.', 'A book in your inventory.'),
    ('/understudy rounds <n>', 'How many finales the players must win for the true ending (default 3).', ''),
    ('/understudy endless true|false', '<b>true</b> = it never ends and comes back stronger each round.', ''),
    ('/understudy fairplay on|off', 'Asks minimap mods (like Xaero\'s) to hide the mob radar and cave view, so the map can\'t '
     'spoil the scares. On by default.', 'Takes effect the next time a player joins.'),
    ('/understudy reset', 'Starts the story again from round 1. What it learned about players is kept.', 'Do this after '
     'testing: test wins count toward the real story.'),
    ('/understudy enabled true|false', 'Turns the whole mod on or off.', ''),
], W3))

s.append(Paragraph('5. Testing tips', H1))
for tip in [
    'Before testing, give it something to learn: type at least 3 chat messages the way you normally do, place blocks of '
    '<b>one</b> type, and walk around one area (and into a cave) for about 2 minutes. Check with ' + code('/understudy status') + '.',
    'Use ' + code('/understudy intensity creator') + ' while testing and ' + code('/understudy cue end') + ' to stop '
    'anything that\'s running.',
    'For cue cards, both players must be in the cast and online. Stand a few blocks apart and try '
    + code('/understudy cue dare Alex greeting') + '.',
    'Some things only show with two players: the fake "joined the game", flicker, split, fake deaths, fake advancements, '
    'compass, forgery and cue cards.',
    'Everything that happens is written to <font name="Courier">world/understudy/events.log</font> on the server, with the '
    'real time, so you can find the moment in your recording.',
    'When you\'re done: ' + code('/understudy reset') + ' and ' + code('/understudy intensity standard') + '.',
]:
    s.append(Paragraph('&bull;&nbsp;&nbsp;' + tip, BODY))


def footer(canvas, doc):
    canvas.saveState()
    canvas.setFont('Helvetica', 7.5)
    canvas.setFillColor(GREY)
    canvas.drawString(15 * mm, 10 * mm, 'Understudy 0.7  -  command guide for testers')
    canvas.drawRightString(A4[0] - 15 * mm, 10 * mm, f'Page {doc.page}')
    canvas.restoreState()


doc = SimpleDocTemplate(OUT, pagesize=A4, leftMargin=15 * mm, rightMargin=15 * mm, topMargin=14 * mm, bottomMargin=16 * mm,
                        title='Understudy 0.7 - Command guide for testers', author='Understudy')
doc.build(s, onFirstPage=footer, onLaterPages=footer)
print('wrote', OUT)
