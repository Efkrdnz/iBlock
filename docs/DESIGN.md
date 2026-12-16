# BlockPhone + BlockSocial: design

Two Fabric mods for Minecraft 1.21.1, built from this one repository.

| Mod | Folder | Mod id | What it is |
|---|---|---|---|
| **BlockPhone** | `phone/` | `blockphone` | The phone: camera, gallery, notes, maps, browsers, settings. Works on its own, offline, single-player or multiplayer. |
| **BlockSocial** | `social/` | `blocksocial` | Add-on that requires BlockPhone. Adds **Blockgram** (photo feed) and **Messages** (direct messages) for the players of a world. Everything is stored in the world save. |
| **Spy Tech** | `spy/` | `spytech` | Add-on that requires BlockPhone and BlockTech. Adds the **GhostNet** hacking app, the GhostNet and Firewall chips, and hack mode (G). The server times every hack and checks range and line of sight. Bugs and security logs are saved in the world; hijacks and jams last a few minutes. It changes BlockTech only through `TechHooks` (who may aim a camera, muted alerts, jammed feeds). |

Players who want only the phone, or servers that want no social features, install BlockPhone alone. BlockSocial must be on the Minecraft server (in single player, the integrated server has it already); on a server without it, the apps say so.

## Look and feel

- **Pixel-art style**: the phone body, status bar and app chrome are drawn as flat pixel rectangles so they stay crisp at every GUI scale. App icons are 16×16 textures drawn at 2× size.
- **The phone** is an item (`blockphone:phone`). Right-click it, or press **P** (rebindable) while it is in your inventory, to open the home screen.
- **Home button** at the bottom of the phone goes back one screen. On the home screen it closes the phone.
- The game keeps running while the phone is open (no pause).

## BlockPhone apps

| App | Plan |
|---|---|
| **Camera** | *Built.* Takes over the view while you keep moving and looking around. Click to take a photo; scroll to zoom (1×–8×); selfie mode (arm held out, GTA style); filters (Vivid, Mono, Sepia, Warm, Cool). Saves to the Gallery with where and when it was taken. |
| **Gallery** | *Built.* Photos and F2 screenshots in two tabs, thumbnail grid, photo viewer with previous/next, full screen and delete. Later: albums, favourites, print a photo as an item or show it in an item frame. |
| **Notes** | *Built*: list (pinned first, then last edited) with search; editor (vanilla multi-line box drawn flat, first line is the title, up to 8000 characters) saved every 3 s after typing and on leaving; pin; delete (tap twice). Stored on the client in `blockphone/notes.json`, the same in every world, like a real phone. **Written book**: the client splits the note into pages as a book lays them out (114 px, 14 lines) and sends title and pages (`blockphone:export_note`); the server strips formatting codes, caps at 100 pages of 1024 characters and a 32-character title, takes one book from the inventory unless in creative, and gives a written book signed by the player (1 s cooldown). In hand: Up/Down pick a note, Enter reads it, Up/Down scroll, Backspace back. Later: checklists, share a note in Messages. |
| **Maps** | *Built*: minimap in hand (see below) and a full map on the big phone: drag to pan, scroll to zoom (1 map pixel = 16 blocks to 4 pixels per block), a follow button, other players, the coordinates of the block under the cursor. **Explored terrain** is remembered: every chunk the client loads is read in the background (16 per tick) as one vanilla map colour byte per column and stored on the client in `blockphone/explored/<world or server>/<dimension>/r.<x>.<z>.bin` (512×512-block regions, deflate-compressed, usually a few KB each), saved every 30 s, on leaving and on quitting. Chunks near you are re-read every 5 s, and loaded chunks on the open map every 3 s, to pick up changes. In the Nether the surface is the first solid block below you. **Coordinate saver** *built*: name and pin colour, saved per world (single-player) or server address in `blockphone/places/` on the client, per dimension; the list shows distance and compass direction, tap to show on the map, bin to delete. Later: in-world waypoint beam, send coordinates to a friend. |
| **Browser** | The real web through **MCEF** (Chromium for Minecraft). Optional dependency: the app says what to install if MCEF is missing. *(Done, except a server switch to disable it.)* |
| **BlockWeb** | An in-game web. Players build simple sites (pages of text, images from their gallery, links) and host them on the server. No real internet needed. |
| **Settings** | *Built*: **Wallpaper** (pictures from any mod or resource pack in `textures/gui/wallpaper/`, colours and gradients, or a Gallery photo or screenshot, cropped to fill), **Notifications** (Do Not Disturb, a switch per app), each app's own settings page, version. Saved in `config/blockphone.json` on the client. Later: sounds, key hints. |
| **App Store** | *Built*: lists every app the installed mods register, with icon, mod name, authors, version, description and screenshots. **Get** / **Remove** puts an app on the home screen or takes it off (the mod stays installed); Settings and the App Store cannot be removed. Apps from a newly installed mod are added to the home screen once. It does not download mods: a mod cannot be loaded without a restart, downloading code from inside the game is a malware risk, and servers need matching mods. Later maybe: a Discover tab linking to addon pages. |

Later ideas: calculator, flashlight, clock/weather, battery and charger block, phone tiers and cases.

### App API

Other mods add apps from their client entrypoint; the full guide is [ADDONS.md](ADDONS.md) and a working example is the `example-app` project.

```java
PhoneApps.builder(id, name, icon).screen(MyAppScreen::new).handheld(MyView::new).badge(() -> n)
        .notifications().settings(MySettingsScreen::new).register();
```

or implement `PhoneApp` directly. App screens extend `AppScreen` (phone body, status bar, coloured title bar), `ScrollingAppScreen` (that, plus scrolling and click areas) or `PhoneScreen` (full screen). `PhoneNotifications.post` shows a pop-up with the app's icon, honouring the player's switches. BlockSocial uses this API for Blockgram and Messages, so it is proven by a real consumer.

- **Home screen**: `PhoneApps.home()` is the player's home screen (order and which apps), `PhoneApps.all()` every registered app. BlockPhone's own apps come first for a new player; addon apps after, in the order they registered. Drag icons on the big phone to rearrange; on the phone in hand, hold Enter (0.6 s) on an app to pick it up (blinking yellow frame, "Move <app>" in the name bar), move it with the arrows (it swaps into the next cell as you go, saved straight away) and press Enter or Backspace to put it down. A short tap on Enter still opens the app, on release.

### How the camera works

- **Entering the camera** closes the phone. The HUD and hand are hidden and a pixel-art viewfinder is drawn instead (corner brackets, focus box, mode, zoom, filter, zoom bar, last photo, key hints).
- **Controls**: attack or use (left/right click) takes a photo, mouse wheel zooms, **R** toggles selfie, **V** cycles filters, **G** opens the Gallery, **Esc** goes back to the phone. R, V and G are rebindable under *Controls → BlockPhone*.
- **Selfie** works like a real phone's front camera, GTA style: the lens is the phone at the end of your outstretched arm, in front of your face and a little toward the hand holding it, looking back at you. Your arm reaches into the picture from a lower corner (the left-hand corner for left-handed players). You always look straight into the lens: the head turns toward the phone wherever it is. Turning your head swings the phone around you; your body turns with it so the arm stays on the lens. The front camera has its own wide lens (90° field of view, still zoomable). Against a wall the phone is pulled in instead of going through it. Nothing is drawn in the holding hand, since the phone is the camera. The pose is only drawn on your own screen; other players see you as normal.
- **Selfie mixins** (client only): the view (`Camera.update`), the arm pose (`BipedEntityModel.setAngles`), the empty hand (`HeldItemFeatureRenderer.render`).
- **Capture**: the frame is read just before the HUD would be drawn, so the photo shows only the world (no viewfinder, HUD or hand). It is scaled to at most 1920 px, the filter is applied exactly, and it is written off the render thread.
- **Viewfinder filter preview** is a colour tint that approximates the filter; the saved photo has the exact filter.
- **Files**: `.minecraft/blockphone/photos/<date>.png`, with a `<date>.json` next to it (see *Photo metadata*).
- **Mixins** (client only): input (`MinecraftClient.handleInputEvents`), Escape (`Keyboard.onKey`), scroll (`Mouse.onMouseScroll`), zoom (`GameRenderer.getFov`), HUD replacement and capture (`InGameHud.render`).

### Photo metadata

Saved next to every photo, and shown in the Gallery under **Info**:

| Field | Notes | Shared when posting |
|---|---|---|
| Taken | real date and time | yes |
| Photographer | player name | yes |
| World | world name (single player) or server name | yes |
| Dimension, biome | | yes |
| Coordinates | block position | **private by default** |
| Facing | compass direction and yaw | yes |
| In-game time | day number and clock | yes |
| Weather | clear, rain, thunderstorm | yes |
| Players nearby | other players within 48 blocks the photographer can see (all nearby players for a selfie) | yes |
| Game mode | | yes |
| Seed | single player only: servers do not send the seed to clients | **private by default** |
| Game and phone version | | yes |
| Camera | photo or selfie, filter, zoom | yes |

Private-by-default fields (marked with a lock) can lead other players to a base. When posting to Blockgram, the poster gets a checklist of these fields; private ones start unticked. Nothing leaves the computer unless the player posts.

## Phone in hand (GTA style)

Holding the phone shows its screen live on the 3D phone in first person. It is drawn into a small 90×150 pixel texture 20 times a second, so it keeps the pixel-art look.

| Key (rebindable) | Action |
|---|---|
| Right-click | Open the big phone (mouse controls) |
| Arrow keys | Move around the home screen or inside an app |
| Enter | Open the selected app; hold to pick it up and move it with the arrows |
| Backspace | Back |

- Holding the phone always holds it up, on the side of the hand holding it (right or left), turned a little toward your eyes so the middle of the view stays clear; there is no separate raised pose.
- The phone stays steady while you move: view bobbing and the turn sway are skipped for the hand while it holds the phone (bobbing still applies to the world view if enabled).
- You keep walking and looking around while using it.
- **Maps** in hand is a live minimap: north up, vanilla map colours with height shading, an arrow for you, dots for other players, pins for saved places, coordinates at the bottom; ↑/↓ zoom.
- **Gallery** in hand flicks through photos with the arrows; Enter opens one full screen.
- Apps without a hand view (Camera, Notes, ...) open full screen when selected.
- Mods add a hand view with `PhoneApp.createHandheldView()` (or the `PhoneApps.register` overload taking a `Supplier<HandheldView>`).
- Third person and the inventory still show the flat item.

## BlockSocial

Everything stays in the world: the Minecraft server (or the integrated server in single player and LAN) stores the posts, comments, likes and messages in the world save. There is no outside service, no account, and nothing to host. Identity is the Minecraft player.

### Blockgram

- **Feed** of the world's posts, newest first, 10 at a time with *Load more*. A bar appears when someone else posts while the feed is open.
- **Post** with **+**: pick a photo from the Gallery (picker mode), write a caption (200 characters), and tick which photo details to share. Coordinates and seed start unticked (see *Photo metadata*). Screenshots have no details.
- **Like** with the heart (or tap the photo), **comment** with the bubble, **i** shows the shared details, the bin deletes. Authors can delete their own posts; operators (permission level 2) can delete any.
- **Everyone / Following** tabs: everyone's posts, or only those of people you follow (and your own).
- **Notifications** (toasts) when someone likes or comments on your post, follows you, or posts something new.

### Profiles and follows

- Tap a name (on a post, a comment, a chat title or a follower list) to open that player's **profile**: their skin face, online or not, a short **bio** (120 characters), counts of posts, followers and following, and a grid of their posts (tap one to open it).
- **Follow** / **Following** toggles a follow; **Message** opens a chat. "Follows you" shows when they follow you back.
- Your own profile (the person icon on the feed) has **Edit bio** instead.
- Followers and following counts open the list of those players.
- There are no follow requests or private accounts: everyone on the world can see every post.

### Messages

- **Conversations** list: newest first, online dot, last message, unread count. **+** lists everyone who has joined the world (online first) to start a conversation.
- **Chat**: bubbles, live updates, time stamps after a pause. Messages reach players who are offline; they see them, and an unread badge on the app icon, when they next join.
- A toast and a chime when a message arrives, except for the conversation that is open.

### How it works

- **Storage**: `<world>/data/blocksocial.dat` (vanilla saved-data NBT: posts, comments, likes, messages, read markers, player names, follows, bios) and `<world>/blocksocial/images/<id>.png`. The last 500 messages of each conversation are kept.
- **Network**: Fabric custom payloads. JSON requests and responses (`request`/`response`), server events (`event`: message, like, comment, post), and photos in binary chunks: uploads in 30 KB chunks (the client packet limit is 32 KB), downloads in 250 KB chunks.
- **Photos** are sent as PNG, scaled to at most 640 px (400 px if still over 1.4 MB). The server checks the PNG signature, decodes it, and refuses anything over 1.5 MB or 1024 px. Clients cache the last 24 downloaded photos as textures.
- **Checks on the server**: texts are trimmed to length with formatting codes and control characters removed; shared details are limited to short, flat values; image ids must be 16 hex digits (no paths); messages only to players who have joined, not to yourself; rate limits per player (one post per 15 s, one comment per 2 s, and so on).
- **Apps from another mod**: both apps are added through BlockPhone's `PhoneApps` API, including the unread badge (`PhoneApp.badge()`) and the Gallery picker (`GalleryScreen.picker`).

### Later

- Stories; report, block and mute; deleting comments; private accounts.
- **Between worlds** (a global feed, messages with friends on other servers) needs an outside service, with accounts verified through Mojang's session server, moderation, terms and a privacy policy, and someone to run it. Set aside for now; the data model (post, author, image, caption, likes, comments, messages) would carry over.

## Roadmap

1. **Phone 0.1**: phone item, home screen, app API, Camera, Gallery, Notes, Maps with the coordinate saver. *(Done.)*
2. **Phone 0.2**: BlockWeb, Browser (MCEF), Settings. *(Done: Settings with wallpapers and notifications, App Store, addon guide and example, BlockWeb (in BlockSocial, since sites are stored on the server), Browser with MCEF.)*
3. **Social 0.1**: Blockgram (posts, likes, comments, shared details) and Messages, stored in the world. *(Done.)*
4. **Social 0.2**: profiles and follows *(done)*; stories, report and block.
5. **Later, maybe**: sharing between worlds through an outside service.

## Build setup

- Minecraft 1.21.1, Fabric Loader 0.19.5, Fabric API 0.116.19+1.21.1, Yarn 1.21.1+build.3.
- Loom 1.17.21 on Gradle 9.9.3 (wrapper), Java 21. Newer Loom versions need Java 25.
- `./gradlew build` builds both jars into `phone/build/libs/` and `social/build/libs/`.
- `./gradlew :social:runClient` starts a dev client with both mods. `:phone:runClient` starts one with the phone only.

## Open questions

- **License**: `fabric.mod.json` says `All-Rights-Reserved` as a placeholder until one is chosen.
- **Names**: BlockPhone, BlockSocial, Blockgram and BlockWeb are working names.
- **Photo items**: a new item that renders its image, or vanilla maps?
- **Zoom sensitivity**: lower mouse sensitivity while zoomed in, like the spyglass?
- **Battery**: on by default, or a config option?
