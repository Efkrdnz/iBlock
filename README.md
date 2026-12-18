# BlockPhone and its add-ons

A pixel-art phone for Minecraft (Fabric 1.21.1), with add-ons for social media, hardware, hacking, banking and a casino.

- **BlockPhone** (`phone/`): camera, gallery, notes, maps with a coordinate saver, a real browser and an in-game web. Other mods can add apps.
- **BlockTech** (`tech/`): hardware for the phone. Security cameras you watch live and turn from your phone, with motion alerts; printers that print your photos as maps and posters; and the MinePro action camera, for filming yourself or strapping to your pets.
- **Spy Tech** (`spy/`): hacker tools on top of BlockTech. The **GhostNet** app and a GhostNet Chip let you bug other players' phones, see through their eyes, ring and track them, hijack and jam security cameras, tap pet MinePros and make printers print junk, or make any of them self-destruct. A Firewall Chip and a phone scan protect you. A Satellite Uplink calls in satellite strikes that blow craters in the map.
- **BlockSocial** (`social/`): Blockgram (share photos, like, comment), Messages (chat with players of your world) and BlockWeb (make little websites). Everything is saved in the world, no outside service.
- **BlockBank** (`bank/`): a bank account in emeralds, ATMs, transfers between players, and paying villagers with your phone. A separate mod that needs BlockPhone (not BlockSocial).
- **BlockCasino** (`casino/`): blackjack against a villager dealer and European roulette, alone or at tables with friends, played with your BlockBank money. A separate mod that needs BlockPhone and BlockBank.
- **BlockNPC** (`npc/`): NPCs with a phone of their own, controlled with `/npc`: they follow you, call you, answer your texts, comment on your posts and take your photo for Blockgram. A separate mod that needs BlockPhone and BlockSocial.

Status: early development. Working: the phone item, home screen, app API, **Camera** (photos and videos with sound, zoom, filters, selfie), **Gallery** (photos, videos and screenshots, viewer, video player, photo details), the **phone in hand** with a live screen and a minimap, **Maps** with saved places, **Notes**, **Settings** (wallpapers, notifications), the **App Store**, **Browser** (the real web, with the MCEF mod), **Blockgram**, **Messages** and **BlockWeb**. Want to make your own apps? Start with the [add-on tutorial](docs/TUTORIAL.md), then the [API reference](docs/ADDONS.md). Players' add-ons are listed in [Community add-ons](docs/COMMUNITY_ADDONS.md). See [docs/DESIGN.md](docs/DESIGN.md) for the plan.

## Phone in hand

Hold the phone and it is up in front of you with a live screen. It stays steady while you walk (no view bobbing or sway for the hand holding it).

| Key | Action |
|---|---|
| Right-click | Lift the phone to your face: the big phone (mouse controls) |
| Arrow keys | Move around the phone in hand |
| Enter | Open the selected app (hold to pick it up and move it) |
| Backspace | Back |

**The big phone.** Right-click and the phone in your hand comes up to your face in your own arm, and its screen becomes the big phone: the world stays in view behind it, and the hotbar and crosshair hide until you put it down. Other players see you holding your phone up in front of you (when the server has BlockPhone too). The game doesn't pause while the phone is up, in single player too. In third person, with the HUD hidden (F1), or without a phone in hand (from another mod's button, say), the big phone is drawn flat in the middle of the screen as before.

The big phone and the phone in hand always show the same app. Right-click opens whatever app the hand shows. **Esc** goes back a page within an app, and from an app's first page puts the phone down with that app still open in your hand. The big phone's **home button** (or Backspace in hand) leaves the app for the home screen, in both.

Apps made for the mouse (Games, Paint, Blockgram and others) still open on the phone in hand: they show there small and live, just like on the big phone. Right-click or Enter lifts the phone to use them, and Escape puts the phone back down with the app still open in your hand.

Open **Maps** in hand for a live minimap (↑/↓ to zoom) that stays on screen while you walk. On the big phone, **Maps** is a full map of everywhere you have explored (remembered between sessions): drag to look around, scroll to zoom, the target button follows you again. **+** saves where you stand (name and pin colour) and the list button shows your saved places with distance and direction; tap one to see it on the map. Tap the coordinates at the bottom to copy them.

## Camera

The Camera works like a real phone's. Open it on the phone in hand and the phone's screen becomes a live viewfinder of what is in front of you, while you keep walking, looking around and using your other hand: hold a sword, a torch or a block in it and carry on playing, even while filming. Hold the phone in your off hand to keep your main hand free.

| Key (phone in hand) | Action |
|---|---|
| Left-click or Enter | Take a photo, or start and stop filming (left-click when the phone is in your main hand; it does not hit or break blocks while the camera is up) |
| ↑ / ↓ | Zoom in and out, smoothly for as long as you hold the key |
| ← / → or B | Photo or video |
| O | Upright (9:16) or sideways (16:9); the phone turns in your hand |
| R | Front or back camera (selfie) |
| H | Flash: auto → on → off |
| M | Video sound: game + mic → game → mic → off |
| V | Next filter |
| G | Open the Gallery |
| Backspace | Close the camera |
| Right-click | The big camera, with a button for every setting |

The phone in hand and the big camera show the same screen: the viewfinder with buttons along the top for the flash, the filter, the shape (9:16 or 16:9) and the video sound, zoom buttons (1x, 2x, 4x, or scroll), **PHOTO / VIDEO**, the shutter, the last shot (tap it for the Gallery) and the button that flips to the front camera. On the big camera every button can be clicked; click the picture (or press Space or Enter) to take the photo, drag on it to aim (right-drag only aims), scroll or hold ↑/↓ to zoom, and the keys above work there too. Zoom glides to each new setting rather than jumping. Esc goes back to the game, with the camera still up in your hand.

The **front camera** is a wide lens (like a phone's 0.5x) held out at arm's length: you see yourself head to feet with the place behind you, whatever your other hand holds. Turn your head to swing the phone around you. It draws the world a second time from the phone, so it costs some frames per second while it is on.

All keys can be changed under *Options → Controls → Key Binds → BlockPhone*. Photos are saved in `.minecraft/blockphone/photos/`, with their details (time, place, biome, seed, ...) in a JSON file next to each. Coordinates and seed are private by default when posting.

**Flash**: with the flash on, a photo lights up the world for a moment (a real light, the same as the flashlight's), and the picture is taken once the light is there. In video mode the light stays on while you film. **Auto** (the default) fires only when it is dark where you stand. The first button at the top left shows the setting; it is yellow when the flash will fire. Like the flashlight, it needs BlockPhone on the server.

### Videos

Press **B** for video mode. Upright 9:16 is the shape for Reels, TikTok and Shorts; press **O** for sideways 16:9 (photos take the same shapes). Press Enter to start filming and again to stop (up to 3 minutes); a red timer shows while it films, and you can walk, fight and build the whole time. Filming stops if you put the phone away. The picture is the game without the viewfinder or your hand, at 30 frames a second, up to 720p (smaller if your game window is). Filters and selfie mode work too. It records the game's sounds and your microphone; **M** switches between game + mic, game only, mic only and no sound. Game sounds are recorded the way you hear them, with your volume sliders: BlockPhone copies every playing sound onto a silent second OpenAL mix that only the recorder listens to, so nothing extra is downloaded and nothing plays twice.

Videos are saved as MP4 (H.264 with AAC sound) in `.minecraft/blockphone/videos/`, with a picture and the same details as a photo next to each. They play in the Gallery's **Videos** tab, with sound: click the picture or press Space to pause, click the bar to jump, F for full screen.

Making videos uses **FFmpeg**. The first time you pick video mode, BlockPhone looks for FFmpeg on your computer, and if there is none it downloads it (25 to 35 MB, once, like MCEF downloads Chromium) into `.minecraft/blockphone/ffmpeg/`. The download is the FFmpeg build JavaCPP publishes on Maven Central, checked against a fixed checksum; it includes the x264 encoder (GPL). To use your own FFmpeg instead, start the game with `-Dblockphone.ffmpeg=/path/to/ffmpeg`. On macOS, the game (Java) needs permission to use the microphone (System Settings > Privacy & Security > Microphone); without it the video has no sound.

## Your phone

- **Wallpaper**: Settings > Wallpaper. Pick a built-in picture, a colour, or one of your own photos or screenshots. Resource packs and mods can add more pictures.
- **Home screen**: drag icons to move them on the big phone. On the phone in hand, hold **Enter** on an app to pick it up, move it with the arrow keys, and press Enter or Backspace to put it down. The **App Store** lists every app your installed mods add; **Get** puts one on your home screen and **Remove** takes it off. Settings and the App Store always stay.
- **Notes**: tap **+** to write; the first line is the title. Notes save as you type and are kept on your computer (`blockphone/notes.json`), so they are the same in every world. In a note, the pin keeps it at the top, the book icon turns it into a written book in your inventory (costs one book in survival), and the bin deletes it (tap twice). On the phone in hand, Notes lists your notes; Enter reads one, Up and Down scroll.
- **Flashlight**: tap the switch (or press Enter on the phone in hand). It lights up the spot you look at, up to 32 blocks away, and the space around you, using vanilla's invisible light blocks. The server places them only in air or still water, moves them as you move, and takes them all away when you turn it off, drop the phone, change worlds or log out. So nothing is left behind, and it needs BlockPhone on the server (single player and LAN always have it). A small torch in the status bar shows it is on. The server also saves where its lights are, so if it crashes with a flashlight on, the lights left behind are removed the next time their part of the world loads. Server owners can turn phone lights off with `/gamerule blockphoneLights false`.
- **Paint**: start a blank canvas (tall, wide or square) or **Draw on a photo** from the Gallery (also the **Edit** button when viewing a photo). Pen, eraser, fill and colour picker, 7 brush sizes and 16 colours. Left click paints, right click erases, the mouse wheel zooms, middle drag moves around, **F** or **Big** fills the whole game window, Ctrl+Z undoes. On a photo, the eraser brings back the original. **Save** adds a new photo to the Gallery and keeps the original, so a painting can be posted like any photo.
- **Games** includes Snake, Brick Breaker, Stack and three more built-in games. Arcade best scores are kept in `blockphone/games.json`.
  - **Chess** lets two players with phones on the same BlockPhone server play against each other. Pick a clock, increment and colour. Enter a player name for a private chat invitation or leave it blank for a shareable code. Click the invitation or enter the code, review the game and choose **Join game**. Invitations expire after five minutes. Clocks keep running while the phone is closed. After disconnecting, rejoin within a minute and reopen Chess to continue before your time runs out. Games end when the server stops.
    - Choose **vs Bot** for an offline game. Pick your colour, minutes and increment, then select Pip (Easy, playful knight moves), Ember (Medium, attacks with checks), Sage (Hard, controls the centre) or Onyx (Expert, calculates deeper exchanges). Bot moves run locally on one low-priority worker. Reopening Chess resumes the game with the clock running. Leaving the world ends it.
    - Automatic dead-position draws cover insufficient material and sealed king-and-pawn walls where all pawns are paired and neither king can reach a capture. Other dead positions, including some fortresses with trapped pieces, can continue until another ending condition is met.
  - **Pebble Isle** is a tiny 3D island. Fly with WASD and Space/Shift, drag to look, and click to break or right-click to build. Pick a material with the wheel or 1–7. The island lasts until you exit Minecraft.
  - **Prism Pop** scores points for placing pieces and clearing rows and columns. Drag a piece onto the board or tap the piece and its destination. Clear lines on consecutive turns for a combo. The round ends when no remaining piece fits.
  - For the arcade games, Space or a click starts and P pauses. Arrows or WASD steer in Snake and Brick Breaker. The mouse also moves the paddle.
- **Notifications**: Settings > Notifications turns pop-ups off per app, or all at once with Do Not Disturb.
- **Operating System**: New profiles start in Sky OS. In Settings > Operating System, choose Legacy OS for the original layout. Existing choices are kept.
- **Ringtone**: Settings > Ringtone picks how the phone rings for calls: Classic, Chime, Marimba, Retro, Pling, Harp (note block tunes) or Silent. Tap one to hear it. Do Not Disturb silences it too.

## Blockgram and Messages

Open **Blockgram** on the phone and tap **+** to post a photo from your Gallery. Write a caption and tick the photo details to share; coordinates and seed start unticked. Tap the heart to like, the bubble to comment, **i** to see shared details. Tap a name to see that player's profile and follow them; the **Following** tab shows only posts from people you follow. The person icon opens your own profile, where you can write a bio.

Open **Messages** and tap **+** to write to anyone who has joined the world, online or not. New messages pop up as a notification and show as a badge on the app icon.

**Links**: web addresses in messages, Blockgram captions and comments, and BlockWeb pages are underlined in blue; tap one to open it. A BlockWeb address such as `shop.block` or `shop.block/prices` opens in BlockWeb; anything else (`https://...`, `www....`) opens in a new tab of the Browser (with MCEF installed). Coordinates such as `100 64 -200`, `100, 64, -200` or `x 100 z -200` open **Maps** centred on that spot, with a red pin and how far and which way it is from you; **+** then saves it as a place. In Maps, tap the coordinates at the bottom to copy them, ready to paste into a message. On a BlockWeb page, the share button at the top sends the page's address to someone in Messages.

**Voice messages**: with nothing typed, the send button in a chat is a microphone. Hold it and talk, then let go to send; slide left before letting go to cancel (Esc cancels too). A voice message can be up to a minute long and must be longer than half a second. Tap one to play it, and tap again to stop. They play at your Master volume times your Voice/Speech volume. Each conversation keeps the sound of its newest 50 voice messages; older ones show as "Voice expired". Server owners can turn voice messages off with `/gamerule blocksocialVoice false`.

**Photos**: tap the picture button left of the text box to pick a photo or screenshot from your Gallery. Anything you typed goes with it as a caption. Tap a photo in a chat to see it big, and **Save to Gallery** to keep a copy in your own Photos. Private photos only go to the two people in the conversation. Each conversation keeps its newest 30 photos; older ones show as "Photo no longer available".

**Calls**: tap the phone at the top right of a chat to call that player. Their phone rings with their ringtone (the players around them hear it too) and shows who is calling; they answer or decline on the phone, or with **Y** (Answer / hang up a call, in Controls) with the phone put away. A call can only reach a player who is online and carries a phone. During a call, **Mute** (or M) stops your microphone, and **End** or Y hangs up. **Video calls**: tap the video camera next to it instead. Your phone's front camera goes to them and theirs comes back, FaceTime style: their picture fills the phone and yours sits small in the corner (while it rings, you see yourself). During any call, the buttons turn your camera off and on, and flip to the back camera to show them what you see. Video is sent about 8 times a second as small pictures through the server, and is never saved. Tap the button at the top left (or press Esc) to put the phone down: with the phone in your hand, the call stays on its screen, live, while you play (a call that starts with the phone in hand shows there too), and Enter or right-click lifts it again. Without the phone in hand, it carries on in a little window in the corner of the game. On the phone's other screens it sits beside the phone; tap that window to make it big again.

You can leave the call screen and keep talking: a green bar at the top of the phone, or of your game screen, shows the call and leads back to it. Calls nobody answers stop after 30 seconds and show as a missed call. Call sound goes through the server to the other player only and is never saved; it plays at your Master volume times your Voice/Speech volume. Server owners can turn calls off with `/gamerule blocksocialCalls false`.

Posts and messages are stored in the world (`<world>/data/blocksocial.dat`, `<world>/blocksocial/images/` and `<world>/blocksocial/voice/`), so the server needs BlockSocial too. Works in single player, LAN and on servers.

## Browser

The **Browser** is a real web browser (Chromium) on your phone. It needs the **MCEF** mod (on Modrinth and CurseForge) installed next to BlockPhone; without it the app says what to install. The first time the game starts with MCEF, it downloads Chromium (about 100 MB).

Type in the bar at the top to search (Google by default; DuckDuckGo and Bing in the app's settings) or to go to an address. Click and type in pages as on a computer; scroll with the mouse wheel. The top bar has back, forward, reload, bookmark, the start page and back to the phone; the start page shows shortcuts, bookmarks and recent pages. Sites get their phone versions and are zoomed to fit; that can be turned off in settings, where you can also clear history and sign out of all sites.

Pages are drawn **sharp**: at about 2.5 pixels per CSS pixel, like a phone's screen, then scaled down to fit. Sites see that pixel ratio and choose their images and video quality to match, so Instagram Reels, Shorts and other videos play in their better quality instead of the low one a small window would get. It costs more drawing at big window sizes (pages are capped at about 4 megapixels); turn off *Sharp pages* in the Browser's settings if the Browser feels slow.

Opening the Browser zooms the phone up until it fills your screen. Each tab is held **upright** (tall: a phone-shaped page down the middle of your screen, so sites use their phone layout and Instagram Reels, TikTok and YouTube Shorts fit) or **sideways** (wide: the whole screen, for videos); the rotate button turns it, and the phone turns with it. Upright, the address is at the top and the buttons at the bottom, as on a phone; sideways, they are all in the top bar. Close it with Escape or the phone button.

**Tabs**: the box with a number shows all your tabs with live previews. Tap one to switch, **x** to close it, **New tab** for another (up to 8). Links that open a new window open in a new tab. Videos in a tab you leave are paused.

**Posting your videos and photos**: when a site asks you to choose a file (Instagram's or TikTok's upload button, say), your Gallery opens instead of the computer's file window. Tap a video or photo and the site gets it; close the Gallery to cancel. Instagram and TikTok only let you upload videos on their computer sites, so tap the **monitor** button first: it asks sites for their computer version (with a desktop browser's User-Agent) and turns the tab sideways to make room. Tap it again for the phone version. Each tab remembers its choice.

**Post straight from the Gallery**: open a photo or video and tap **Post**, then the site: **Insta** or **TikTok** for videos, **Insta** for photos. The Browser opens that site in a new tab, already on its computer version, with the file ready: sign in if you need to, start a new post (on Instagram: Create, then *Select from computer*; on TikTok: *Select video*) and the file is added without the picker. If the site's upload button does not take that kind of file, the picker opens as usual. A strip along the bottom of the page says what to do; its **x** drops the file, and it is also dropped after 20 minutes. You still write the caption and press Share on the site yourself.

**Saving pictures and videos to the Gallery**: right-click a picture or video in a page for **Save picture to Gallery** / **Save video to Gallery** (and **Open picture in new tab**, or **Open link in new tab** on links). It finds the picture even under the see-through layers sites such as Instagram put over theirs. Downloads go to the Gallery too: a site's download button for a picture or video saves it there, and other kinds of file are not downloaded. A message at the top of the page says when it is saved, with **View** to open the Gallery. Pictures become PNG photos whatever the site sent (JPEG, PNG, GIF, WebP, AVIF...; WebP and AVIF are converted with FFmpeg, fetched the first time like for filming) and videos become MP4s in the **Videos** tab, so both can be drawn on, posted to Blockgram or posted back to a site. Each remembers the site it came from (*Saved from* in its details). Videos that sites stream in pieces (most on Instagram, TikTok and YouTube) are not a single file and cannot be saved; the menu says so.

Pages keep running when you close the Browser: the current tab plays on in the phone in your hand, held upright or sideways like the tab, so you can watch or scroll Reels while you walk around. Putting the Browser away does not pause them: sites such as Instagram stop videos when their window is hidden or loses focus, so pages are always told they are on screen and focused, and whatever was playing when you closed the Browser carries on. In hand, Up and Down scroll (one Reel at a time), Enter plays or pauses, Left and Right go back and forward, Backspace puts the page away, and right-click opens it full screen again. Leaving the world closes the pages; the tabs stay and load again. Sites stay logged in between game sessions. Bookmarks and history are saved on your computer in `blockphone/browser.json`.

## Spotify

**Spotify** logs in with your own Spotify account, through Spotify's real sign-in page, and turns the phone into a remote for it. Search songs, albums and playlists; play your playlists and Liked Songs; pause, skip, jump through a song, shuffle, repeat, like songs, change the volume, and choose where the music plays (your computer, your phone, a speaker) under Devices. The music itself plays from the Spotify app on one of those devices. Web pages and apps cannot play Spotify's protected audio themselves, and Spotify allows no other way, so the sound comes from your own Spotify app, not the phone in the game. With the Spotify app open on the same computer as Minecraft, you hear it the same way.

On the phone in hand, Spotify shows what is playing: Enter plays or pauses, Left and Right skip, Up and Down change the volume, and right-click opens the full app.

**Setting it up** (once): Spotify only lets an app log people in with a *Client ID* from its developer dashboard, so the app walks you through making one:

1. Go to [developer.spotify.com/dashboard](https://developer.spotify.com/dashboard), log in and press **Create app**.
2. Under **Redirect URIs** add `http://127.0.0.1:43821/callback` exactly, and tick **Web API**.
3. Copy the app's **Client ID** into the phone (Spotify > Set up, or Settings > Spotify > Connect Spotify).
4. Tap **Log in with Spotify**: Spotify's sign-in page opens in your web browser; agree, and you are logged in.

Spotify's own rules: making a Client ID needs Spotify Premium, and pressing play, skip and the like works only for Premium accounts. Without Premium you can still see what plays, search and browse. Up to 5 people can use one Client ID: add their Spotify e-mail under **User Management** in the dashboard. Spotify only lists the songs of playlists you made or collaborate on; other playlists still play with **Play**.

Your password goes to Spotify only. The login is kept on your computer in `blockphone/spotify.json`; Settings > Spotify > **Log out** removes it. A modpack can set a Client ID for everyone with the Java option `-Dblockphone.spotify.clientId=<id>`.

## BlockWeb

**BlockWeb** (part of BlockSocial) is a small web inside your world. Tap **+ Create a site**, pick an address such as `shop` (your site is then `shop.block`), a title and a colour. Tap the pencil to edit a page and the gear for the site's settings: its title and colour, adding up to 10 pages, deleting pages or the whole site. Each player can have 3 sites.

Pages are written one line at a time:

```
# Big heading
## Small heading
Plain text
- A bullet
> A quote
---
[Our prices](prices)          a button to another page of your site
[Bob's farm](bob.block)       a button to another site (or bob.block/page)
[Our shop](https://...)       a button to the real web, opened in the Browser
[Our base](100 64 -200)       a button that shows a spot in Maps
![Caption](img:...)           a picture: the editor's Photo button adds it from your Gallery
```

Addresses typed in plain text (`bob.block`, `www.example.com`) become links too. The share button at the top of a page sends its address to someone in Messages, where they can tap it to open the page.

Type an address in the bar at the top of BlockWeb to go straight to a site, or browse every site in the world by newest or most visited. Sites are saved in the world; the owner and operators can edit them.

## BlockTech: cameras and printers

BlockTech is a separate mod (`tech/`) that needs BlockPhone. It adds two blocks and two phone apps.

**Security Camera** (iron ingots around a glass pane and redstone). Put it on a wall, a floor or a ceiling. It shows up in the **Cameras** app, where you can watch it live with the phone held sideways. Drag the mouse or use WASD/the arrow keys to turn it, scroll to zoom, and press Q/E to switch between cameras. How far a camera turns depends on where it was placed:

- **Wall:** pans 75° to either side of straight out, and tilts from a bit up to steeply down. It never looks into the wall.
- **Ceiling:** turns all the way round and looks down.
- **Floor:** turns all the way round and looks ahead or up.

The camera's new aim is saved on the block, so the head visibly turns in the world for everyone. A camera's settings (the gear icon) let you rename it and turn **motion alerts** on or off. With alerts on, your phone gets a notification when a monster or another player walks into its view, at most once every 30 seconds per camera. You show up on your own cameras like anyone else. Feeds work while you're within render distance of the camera; further away they show "No signal".

**Printer** (paper over iron, redstone and iron). Use paper on it to load paper, and ink sacs or black dye to add ink (8 ink per item). In the **Print** app, pick a printer, a photo from the Gallery, and a size: 1×1, 2×1 or 2×2 maps. Then press Print. The phone converts the photo to map colours (with dithering) and shows a preview. The printer pushes out locked maps that you can hold or put in item frames; each piece is labelled, for example "Photo (top left)". Each map uses one paper and one ink, and creative players print for free.

Only the person who placed a camera or printer sees it on their phone and can control it.

![Cameras app](docs/images/blocktech/cameras_app.png)
![Live feed from a wall camera](docs/images/blocktech/feed.png)
![Live feed from a ceiling camera](docs/images/blocktech/feed_ceiling.png)
![Print app](docs/images/blocktech/print_app.png)
![A printed 2×2 poster in item frames](docs/images/blocktech/poster.png)

### MinePro action camera

**MinePro** (iron ingots around a glass pane, over iron, redstone and iron). It has two uses:

- **Wear it** (use it, or put it in the helmet slot). Press **F7**, or Record in the **MinePro** app, to film yourself. It works like a screen recorder (OBS): the video contains exactly what is on your screen, including the world, the hotbar, chat, and the phone whenever you use it. A small REC light and timer appear in the top-right corner while filming, but they're drawn after each frame is taken, so they don't appear in the video. Filming stops if you take the MinePro off.
- **Strap it to a pet.** Use it on a tamed pet you own (a dog, cat, parrot, horse, and so on). Everyone sees the camera on the pet's head. In the MinePro app, tap the pet to watch live from its head as it moves and looks around. Scroll to zoom, press **R** to film, and press Q/E to switch between pets. To take it off, sneak and use an empty hand on the pet. If the pet dies, the MinePro drops.

You can also press **R** (or the red button) in a security camera feed to film it. Feed videos contain only the camera's picture, not the phone frame around it. All videos go to the phone's **Gallery** with the game's sound (and the microphone, if it's turned on in the Camera app). There's no length limit; a recording runs until you stop it.

![MinePro app](docs/images/blocktech/minepro_app.png)
![A dog wearing a MinePro](docs/images/blocktech/minepro_on_dog.png)
![Watching from the dog's MinePro](docs/images/blocktech/minepro_dog_feed.png)
![A frame of MinePro footage: the phone, as you saw it](docs/images/blocktech/minepro_footage_phone.png)

Tests and a scripted screenshot tour:

```bash
./gradlew :tech:runGametest
```

```bash
xvfb-run -a -s "-screen 0 1280x720x24" ./gradlew :tech:runDemo
```

## Spy Tech: GhostNet

Spy Tech needs BlockTech. It adds two chips and a Satellite Uplink (Tools tab), the **GhostNet** app and the **Security** app.

**Jailbreak.** GhostNet isn't in the App Store. Every phone starts with **Security** instead, which only protects you: it scans your phone for bugs and keeps your security log. To get GhostNet, carry a phone and use (right-click) a **GhostNet Chip**. The chip is used up, your phone is jailbroken, and GhostNet replaces Security on your home screen, with everything Security had. The jailbreak is for good and belongs to you, not to one phone item. Server owners can set `requireJailbreak` to `false` in `config/spytech.json` to give everyone GhostNet.

<img src="docs/images/spytech/jailbreak.png" width="420" alt="Before and after a jailbreak: Security becomes GhostNet">

After the jailbreak, the chips and the uplink work as long as they're anywhere in your inventory:

- **GhostNet Chip** (gold nuggets in the corners, redstone, an ender pearl in the middle) lets you hack. You need a second one after the jailbreak.
- **Firewall Chip** (gold nuggets in the corners, copper ingots, a redstone torch in the middle) protects your phone. Hacks against you take 2.5 times longer, and the warning shows who is hacking you.
- **Satellite Uplink** (a daylight detector on top, diamonds either side of a GhostNet Chip, iron ingots and a block of redstone below) calls in satellite strikes.

**Hack mode.** With a jailbroken phone, carry a GhostNet Chip and press **G**. The edges of the screen darken and GhostNet puts a small round marker over everything within 32 blocks that it can hack: other players' phones, security cameras, printers, and MinePros on pets. Look at one to pick it. A card next to it lists what you can do, and **1** to **4** choose an action. In hack mode the number keys don't change your hotbar slot. A hack takes a few seconds and fills a ring around the marker while it connects. It only works while you keep the target in sight and in range: walk away, or let a wall get in between, and the connection is lost.

| Target | Hack | Then |
| --- | --- | --- |
| A player's phone | **Plant bug** (4 s) | **Eyes**: watch live through their eyes, and **R** films it. **Ring**: their phone rings out loud for everyone nearby to hear. **Track**: a marker shows where they are, through walls, and points the way when they're off screen. **Self-destruct** (5 s): the phone overheats. Its owner gets a 4-second warning to throw it away (**Q**). If it's still in their pocket, it blows up on them; if they dropped it, it blows up where it landed; if they stashed it in a chest, it dies quietly. A blown-up phone loses every bug in it. **Remove bug** is in the app. |
| Security camera | **Hijack** (3 s): watch and turn it for 3 minutes. **Jam** (2 s): for 2 minutes its owner sees only static and gets no motion alerts. **Self-destruct** (5 s): it sparks and beeps for 3 seconds, then explodes and takes a chunk of the wall with it. | Inside a hijacked feed GhostNet keeps scanning from the camera's lens, so you can hack what the camera sees with 1 to 4. That includes the next camera, and you hop straight to it, or a player walking past. |
| MinePro on a pet | **Tap feed** (3 s). **Self-destruct** (5 s): the MinePro pops off the pet with a small bang that hurts it but doesn't break blocks. | Watch from the pet's head for 3 minutes. |
| Printer | **Print junk** (2 s): one page. **Paper storm** (2 s): it prints junk every half second until it runs out of paper or ink. **Self-destruct** (5 s): it sparks, then explodes. | Pages of static with HACKED across them, using the owner's paper and ink. |

Owners get a notification and a log entry when one of their devices is blown up or flooded with junk.

**Being hacked.** The moment someone starts hacking your phone, a card at the top of your screen says someone is getting into your phone and shows how far along they are, while the screen edges glow red. Get out of range or behind a wall to cut them off. Without a Firewall Chip the source is "unknown"; with one, you see the hacker's name. Bugs are silent once planted. In Security (or GhostNet), **Scan for bugs** finds and removes every bug in your phone, and the hacker is told their bug was found. With a Firewall Chip the result also says who planted them. Owners get a notification when one of their cameras is hijacked or jammed, their printer is hacked or their pet's MinePro is tapped. **Your phone** keeps a log of all of it.

**Satellite strikes.** Carry a Satellite Uplink, open GhostNet and tap **Open the map**. You get a top-down map of the land around you, drawn like a Minecraft map, with the phones you bugged on it. Drag to move it and scroll to zoom. Click to aim, set the blast size with **−** and **+** (3 to 12 blocks), and press **Fire**. A red ring appears on the ground and a beam comes down from the sky, with a beep that speeds up. Everyone within 32 blocks of the blast gets a warning with a countdown, and if they're inside it, how far they have to run. Six seconds later the strike lands. It vaporises everything in the circle, leaves a scorched crater with magma and fires around the edge, and does heavy damage to anyone still inside. Bedrock, obsidian and other blast-proof blocks survive. A strike reaches 160 blocks, needs an open sky (no signal in the Nether or the End), can't hit spawn protection, and the uplink then recharges for 10 minutes.

**GhostNet app.** Shows your bugged phones (Eyes, Ring, Track and Remove for each), the cameras and MinePros you control and how long you have left, a bug scan, and the log.

Server settings are in `config/spytech.json`: range, how long each hack takes, how long hijacks and jams last, the firewall slowdown, the scan cooldown, and `hackPlayers` (set to false to protect players' phones while still allowing device hacks). For strikes: `satelliteStrikes` (turn them off), `strikeBreaksBlocks` (false keeps the damage but leaves the world alone), `strikeRange`, `strikeMinRadius`, `strikeMaxRadius`, `strikeWarningSeconds`, `strikeCooldownMinutes` and `strikeDamage`. For self-destruct: `selfDestruct` and `overloadPhones` (turn them off), `overloadSeconds`, `fuseSeconds`, `phoneFuseSeconds`, `overloadPower`, `phoneBlastPower`, `mineProPower`, `overloadBreaksBlocks` and `stormPages`.

![Hack mode](docs/images/spytech/hack_mode.png)
![Planting a bug](docs/images/spytech/breaching.png)
![Access granted](docs/images/spytech/access_granted.png)
![A hijacked camera: hack what it sees](docs/images/spytech/hijacked_camera.png)
![Eyes: through a bugged player's eyes](docs/images/spytech/eyes.png)
![Tracking a bugged phone](docs/images/spytech/tracking.png)
![Someone is hacking you](docs/images/spytech/intrusion.png)
![GhostNet app](docs/images/spytech/ghostnet_app.png)
![GhostNet: your phone's security](docs/images/spytech/ghostnet_security.png)
![A printer's hacks](docs/images/spytech/printer_options.png)
![A camera set to self-destruct](docs/images/spytech/camera_fuse.png)
![It blew up](docs/images/spytech/camera_blown.png)
![Your phone is overheating](docs/images/spytech/phone_overheating.png)
![Aiming a satellite strike](docs/images/spytech/satellite_map.png)
![The strike is marked](docs/images/spytech/strike_marked.png)
![Impact](docs/images/spytech/strike_impact.png)
![The crater](docs/images/spytech/crater.png)
![A strike is coming for you](docs/images/spytech/strike_warning.png)

Tests and a scripted screenshot tour:

```bash
./gradlew :spy:runGametest
```

```bash
xvfb-run -a -s "-screen 0 1280x720x24" ./gradlew :spy:runDemo
```

## BlockBank

Open **Bank** on the phone to see your balance and every payment, newest first. It updates live.

<img src="docs/images/blockbank/bank_app.png" height="300" alt="The Bank app"> <img src="docs/images/blockbank/atm.png" height="300" alt="The ATM"> <img src="docs/images/blockbank/pay_villager.png" height="300" alt="Paying a villager with the phone in the trade slot">

- **ATM**: craft one (a row of iron ingots on top, glass pane, emerald, glass pane in the middle, iron ingot, redstone, iron ingot at the bottom; or find it in the Functional Blocks tab), place it and right-click it. **Pay in** a number of emeralds, **Pay in all emeralds** (emerald blocks count as 9), or **Take out** emeralds. You have to stand at the ATM.
- **Send**: tap Send, pick anyone who has joined the world (online or not), type an amount and an optional note. They get a notification on their phone.
- **Pay villagers by phone**: in a villager's trade screen, put your phone in the slot where the emeralds go. If your account has enough, the trade appears and taking it takes the emeralds from your account; the phone stays in the slot, so shift-click buys again until the money runs out. Trades that also need an item (like a book) take it from the other slot as usual. Picking another trade in the list keeps the phone in the slot.
- **Phone in hand**: the Bank shows your balance and latest payments; Up and Down scroll, Enter refreshes.
- **Commands**: `/bank balance` for everyone; operators also have `/bank balance <player>`, `/bank add|take|set <players> <amount>`.

Accounts are saved in the world (`<world>/data/blockbank.dat`), so the server needs BlockBank too. Works in single player, LAN and on servers.

## BlockCasino

Open **Casino** on the phone and it turns sideways and fills the screen, like the Browser. Pick a table in the lobby; your bank balance is at the top right. Back (the arrow or Esc) goes to the lobby, and from the lobby closes the Casino.

<img src="docs/images/blockcasino/lobby.png" width="420" alt="The Casino lobby"> <img src="docs/images/blockcasino/blackjack.png" width="420" alt="Blackjack with the villager dealer"> <img src="docs/images/blockcasino/roulette.png" width="420" alt="Roulette"> <img src="docs/images/blockcasino/rooms.png" width="420" alt="Tables with friends"> <img src="docs/images/blockcasino/blackjack-friends.png" width="420" alt="Blackjack with friends"> <img src="docs/images/blockcasino/roulette-friends.png" width="420" alt="Roulette with friends">

- **Blackjack**: a villager in a red croupier's cap deals at a C-shaped table. Its hands rest on the felt; for each card it reaches to the shoe, takes one and flicks it to its place, turns its hole card over by hand, and its eyes follow the cards. It shakes its head when you win. Click the chips to make your bet (right-click takes one off), then **Deal**, and **Hit**, **Stand** or **Double**. Six decks, the dealer stands on all 17s and peeks for blackjack, blackjack pays 3 to 2, double on your first two cards. No splitting or insurance yet. Close the Casino in the middle of a hand and it is still there when you come back; leave the server and the hand is played out as if you stood, and anything you won is paid.
- **Roulette**: European, one zero. Pick a chip, click the table to put it down (right-click takes it off), then **Spin**. A number pays 35 to 1, a dozen or column 2 to 1, red/black, odd/even and 1-18/19-36 even money. **Rebet** puts the last spin's chips back.
- **Tables with friends**: from the lobby, start a blackjack or roulette table, open to anyone on the server or only to the friends you invite (**Invite** at the table lists who is online; they get a phone notification and a badge on the app). The rooms page lists the tables you can join, invitations first.
  - *Blackjack* seats five round the C of the table, all against the same dealer, who reaches to every seat. Everyone bets, and the cards come out once all have bet, or 15 seconds after the first bet. Each player then has 25 seconds for their turn (they stand if the clock runs out), the dealer plays, and each seat shows what it won.
  - *Roulette* takes up to eight players on one wheel, each with their own chip colour, and everyone sees everyone's chips. The wheel spins 20 seconds after the first chip goes down, or when the host presses **Spin now**.
  - Getting up (back or Esc) gives back a bet that hasn't been played yet. A blackjack hand already dealt stands and is still paid, even if you leave the server. Closing the phone keeps your seat, and opening the Casino again takes you back to the table. The host role passes on when the host leaves, and the table closes when the last player goes.
- **Money**: bets come out of your bank account and winnings go back in; each shows in the Bank app's statement. Bets are 1 to 1,000 emeralds a hand (the whole roulette table counts as one).
- **Fair**: the server deals the cards (six shuffled decks, from a secure random generator) and spins the wheel. Your phone is only told a card once it is face up, so the dealer's hole card can't be read early.
- **Phone in hand**: the Casino shows your balance; right-click to play.

The server needs BlockCasino (and BlockBank) too. Works in single player, LAN and on servers.

## BlockNPC

`/npc spawn <name>` puts someone next to you who follows you around, looks at you and has a phone. On your phone they are like any player: text them, call them, or open their Blockgram profile. No cheats are needed for your own NPCs (up to 3 each; operators have no limit and control everyone's).

<img src="docs/images/blocknpc/call.png" width="420" alt="On a call with an NPC"> <img src="docs/images/blocknpc/video-call.png" width="420" alt="A video call"> <img src="docs/images/blocknpc/chat.png" width="420" alt="Asking for a call in a text"> <img src="docs/images/blocknpc/photo.png" width="420" alt="The photo it took of you, on Blockgram">

| Command | What the NPC does |
| --- | --- |
| `/npc call <npc>`, `/npc video <npc>` | Calls you, with or without video. On the call, type to talk; its answers show as subtitles. |
| `/npc hangup <npc>` | Ends its call. |
| `/npc photo <npc>` | Comes over, takes your photo and posts it on Blockgram with your coordinates. To choose the caption: `/npc photo <npc> <player> <caption>`. |
| `/npc comment <npc> [text]` | Comments on your latest Blockgram post. |
| `/npc message <npc> <player> <text>` | Texts you. |
| `/npc say <npc> <text>` | Says it on the call, or in chat to everyone near. |
| `/npc follow`, `stay`, `wander`, `come <npc>` | Follows you, waits, strolls around, or comes to you from anywhere. |
| `/npc goto <npc> <x> <y> <z>` | Walks there and stays. |
| `/npc auto <npc> true\|false` | Whether it answers texts and comments on players' new posts by itself (on at first). |
| `/npc list`, `/npc remove <npc>` | Shows your NPCs, or removes one. |

You can also just ask, in a text or on a call: "call me", "video call me", "take a photo of me", "follow me", "come here", "wait here", "where are you?". Only its owner can send it places. It looks for words it knows and sends nothing to any online service.

**The photo shows everyone on the server where you are**, as its coordinates are in the caption. Only you (or an operator) can have one taken of you.

## Build

Requires Java 21.

```bash
./gradlew build
```

Jars end up in `phone/build/libs/`, `social/build/libs/`, `tech/build/libs/`, `spy/build/libs/`, `bank/build/libs/`, `casino/build/libs/`, `npc/build/libs/` and `example-app/build/libs/` (the example addon, not needed to play).

## Run in development

On Windows, two files at the top of this folder do it for you:

- **`update.bat`** pulls the latest changes for the phone and every add-on (they all live in this repository). It needs [Git](https://git-scm.com/download/win).
- **`launch-dev-client.bat`** builds everything and starts Minecraft with the phone, all five add-ons and MCEF (for the Browser). It needs Java 21. The game folder, with your worlds, is `run/` next to it.

On any system, the same client is:

```bash
./gradlew :devclient:runClient
```

To start with just the phone and one add-on, use that add-on's project instead:

```bash
./gradlew :social:runClient
```

This starts Minecraft with the phone and BlockSocial. Every player gets a free phone the first time they join a world (turn this off with `/gamerule blockphoneStarterPhone false`). To make more, craft one (iron ingots around a glass pane, redstone and a copper ingot), or find it in the BlockPhone tab of the creative inventory. Hold it and right-click for the big phone.

For the bank: `./gradlew :bank:runClient`. Its in-game tests run on a headless server with `./gradlew :bank:runGametest`, and `./gradlew :bank:runDemo` plays a scripted tour that saves screenshots in `bank/build/demo/screenshots/` (it needs a display; on a server use `xvfb-run`).

For the casino: `./gradlew :casino:runClient`, with `./gradlew :casino:runGametest` for its tests and `./gradlew :casino:runDemo` for a scripted tour that deals a hand, spins the wheel and saves screenshots in `casino/build/demo/screenshots/`.

For the NPCs: `./gradlew :npc:runGametest` for the tests and `./gradlew :npc:runDemo` for a scripted tour with calls, texts, a comment and a photo, with screenshots in `npc/build/demo/screenshots/`.
