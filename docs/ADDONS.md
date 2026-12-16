# Making apps for BlockPhone

This is the reference. New to it? Start with the step-by-step [tutorial](TUTORIAL.md), which builds a small app from an empty mod. When it's done, [share it](COMMUNITY_ADDONS.md).

Any Fabric mod can add apps to the phone. Players find them in the phone's **App Store**, where they choose which apps are on their home screen. The App Store only lists apps from mods that are installed: it does not download anything.

A complete, working example is in [`example-app/`](https://github.com/Efkrdnz/iBlock/tree/main/example-app): the **Pinger** app, with a screen, a view for the phone in hand, a badge, notifications, a settings page and a wallpaper. Run it with `./gradlew :example-app:runClient`.

## Setup

Depend on BlockPhone in `fabric.mod.json`:

```json
"depends": { "blockphone": "*" }
```

and compile against its jar (in this repository, `implementation project(path: ':phone', configuration: 'namedElements')`). Everything below is client-side: register apps from a `client` entrypoint.

## Registering an app

```java
PhoneApps.builder(MyMod.id("notes2"), Text.translatable("app.mymod.notes2"), MyMod.id("textures/gui/app/notes2.png"))
        .screen(NotesScreen::new)             // the big phone (mouse); required
        .handheld(NotesHandheldView::new)     // the phone in hand (arrow keys); optional
        .badge(() -> unreadCount)             // red number on the icon; optional
        .notifications()                      // you post notifications: Settings gets a switch
        .available(() -> unlocked)            // hide the app until it's unlocked in game; optional
        .settings(NotesSettingsScreen::new)   // your page in Settings > Apps; optional
        .register();
```

Or implement `PhoneApp` yourself and call `PhoneApps.register(app)`; every method but `id`, `name`, `icon` and `open` has a default.

- **Icon**: a 16×16 PNG, drawn at 2× on the home screen and in the App Store.
- **Screen**: gets the home screen as its parent, to go back to. Return `null` from `open` to close the phone instead (the Camera does this to take over the view).
- **Id**: its namespace is taken as your mod id, for the mod name, authors and version shown in the App Store. Override `PhoneApp.modId()` if they differ.

## OS and phone model variants

Keep one app ID, one home position and one source of data. Register a default screen as before.
The default preset pairs `PhoneAppearance.CLASSIC_OS` with `CLASSIC_MODEL`. The Sky preset
pairs `PhoneAppearance.SKY_OS` with `PRO_MODEL`. Settings → Operating System changes both
locally. Read `PhoneAppearance.os()` and `PhoneAppearance.model()` at open time.

```java
var sky = PhoneTarget.forOs(PhoneAppearance.SKY_OS);
var pro = PhoneTarget.forModel(PhoneAppearance.PRO_MODEL);
PhoneApps.builder(id, title, defaultIcon)
        .screen(Inbox::new)
        .screen(sky, SkyInbox::new)
        .screen(pro, ProInbox::new)
        .screen(PhoneTarget.both(PhoneAppearance.SKY_OS, PhoneAppearance.PRO_MODEL), CompactInbox::new)
        .icon(sky, skyIcon)
        .handheld(pro, SmallInbox::new)
        .settings(sky, SkyPreferences::new)
        .register();
```

Each of the four factories or values resolves **independently** in this order.

1. Exact OS and model pair
2. OS alone
3. Model alone
4. The original factory or icon

Registration order never changes the result. Duplicate targets for a given property throw
`IllegalArgumentException`. No handheld factory keeps the screen mirror. A selected screen
factory returning null still closes the phone. An in-hand view that implements its own
`openFullScreen` controls that transition. Delegate to your registered app's `open(home)` to
use the same selection there. Custom `PhoneApp` implementations can use
`PhoneVariants<T>.current(fallback)` and override `variantIcon()` to take priority over built-in
Sky artwork. Use a 16×16 resource identifier for an icon. Existing registrations need no edits.

See [BlockSocialClient](../social/src/main/java/io/github/efkrdnz/blocksocial/client/BlockSocialClient.java)
and [SkyMessagesScreen](../social/src/main/java/io/github/efkrdnz/blocksocial/client/messages/SkyMessagesScreen.java)
for a working alternate inbox that shares conversations, calls and unread counts.
Run `./gradlew :phone:checkPhoneBehavior` for selection and transfer checks.

### Sky appearance and in-hand input

When drawing a Sky screen, query `ModernUi.colors()` at draw time. Its immutable palette
returns `bg()`, `card()`, `ink()`, `muted()`, `line()`, `tint()`, `hover()` and `blue()`.
Use `ModernUi.ACTION` behind white text. The blue link colour changes with dark mode.
Call `ModernUi.finishLayer(ctx)` before an immediate texture draw that overlaps a rounded
panel. Do not tint photos or icons. Use the screen's `textRenderer` for text measurements,
wrapping and clicks. A custom screen outside `PhoneScreen` can use `PhoneFonts.ui(client.textRenderer)`.
The default host font and the classic preset are unchanged.

A normal `PhoneScreen` can be mirrored in hand. Mouse motion, primary click and scroll
use the same screen coordinates as the mirror. A non-phone viewer such as a camera feed
must be opened explicitly with `HandheldPhone.openViewer(screen)` from the selected control.
Keep the phone page as its parent to return to it when the viewer closes.

## Screens

- `AppScreen`: the phone body, status bar and a title bar in your colour. Draw in `renderApp`, below `appTop()`.
- `ScrollingAppScreen`: an `AppScreen` with scrolling. Draw in `renderScrolled` and register clickable areas with `hit(x, y, w, h, action)` while drawing. It also has `addTitleButton` (and `clearTitleButtons` to swap them), `drawWrapped`, `drawHeading` and the colours `TEXT`, `MUTED` and `CARD`.
- `PhoneScreen`: the whole phone screen, for apps without a title bar.
- `PixelButton`: a flat button in the phone's style.
- `GalleryScreen.picker(parent, title, onPick)`: the Gallery as a photo picker. `GalleryScreen.mediaPicker(parent, title, photos, videos, onPick, onCancel)` can offer videos too (a chosen video is passed as its MP4 file) and tells you if the player backs out. `VideoStorage` lists the camera's videos.

Use `frame` (`PhoneFrame`) for the screen's bounds. Keep everything inside the phone screen: `PhoneScreen` clips to it, and any `enableScissor` you call must be matched by `disableScissor` in the same frame.

## The phone in hand

Without a hand view, an app opened on the phone in hand shows its big-phone screen there, small and live (redrawn ten times a second), just to look at: right-click or Enter lifts the phone to use it, and Escape puts it back in the hand, still open. That needs the app's screen to extend `PhoneScreen`. Write a hand view when the app is worth using with the arrow keys.

A `HandheldView` is drawn 20 times a second into a small texture (90×140 below the status bar) on the 3D phone. Draw at 1:1 pixels and keep it readable. Scissor does not work there. `onNavigate` gets the arrow keys (`UP`, `DOWN`, `LEFT`, `RIGHT`), Enter (`SELECT`) and Backspace (`BACK`). Return `false` for `BACK` to let the phone close the app.

A view can also turn the phone sideways (`landscape()`: `render` then gets a wide area and the status bar is hidden), show a texture at its own resolution over the whole screen instead of drawing (`screenImage()`, upright or sideways, as the Browser does for pages), and name the screen that right-click opens while it shows (`openFullScreen`). Show a view from code with `HandheldPhone.show(view)`.

## The phone's camera

`PhoneLens` gives apps the phone's camera without taking over the player's view. Call `PhoneLens.request(priority, selfie, zoom, wide)` every tick while you need it (`PRIORITY_CAMERA` is the Camera app's; use `PRIORITY_CALL` or lower so the Camera app wins while it is open). Then `PhoneLens.draw(ctx, x, y, w, h, cover)` draws the live picture in any screen, `PhoneLens.snapshot(w, h)` reads a small copy back (render thread), and `PhoneLens.addFrameListener` runs your code each frame once the picture is new. The front camera (`selfie`) draws the world a second time, so only ask for it while it shows.

For moving pictures on the phone in hand, extend `LiveHandheldView` instead of implementing `HandheldView`: its `paint(ctx, width, height)` runs every frame at three times the phone's pixels, so a camera picture drawn there keeps its detail. BlockSocial's video calls use both.

## Notifications

```java
PhoneNotifications.post(MyMod.id("notes2"), Text.literal("Reminder"), Text.literal("Feed the cat"));
```

This shows a pop-up with your app's icon and plays a chime. The player can turn it off for your app, or turn on Do Not Disturb, in Settings > Notifications; `post` then returns `false`. Call `.notifications()` on the builder (or override `hasNotifications()`) so your app is listed there.

## Games folder

Register a playable screen in the Fabric client initializer. Add one marker to the existing builder.

```java
PhoneApps.builder(id("timing"), Text.translatable("app.blockphone_example.timing"),
                id("textures/gui/app/timing.png"))
        .game()
        .screen(TimingScreen::new)
        .register();
```

A direct `PhoneApp` implementation can override `isGame()` to return true. It defaults to false.
Use a stable namespaced id. The same `.available(...)` check applies to store discovery and launch.
Keep any server-side permission checks in the addon. The store saves the local install choice in
the existing phone settings. It never fetches or loads a JAR. A game without a custom handheld
view uses the existing screen mirror.

Run `:example-app:runClient` with a fresh profile. Pinger appears on Home. Open App Store,
get On Beat, then open Games on Home and select its icon. Tap on green or press Space.
Remove the game in the store to hide it again. Locked games stay hidden until unlocked.
The three bundled games start installed unless the previous Games app was removed.
The folder is a launcher tile only. Use `PhoneApps.all()` for registered apps and
`PhoneApps.home()` for launcher tiles.

## App Store page

- **Description**: the language key `app.<namespace>.<path>.description`, or override `description()`. Without either, your mod's `fabric.mod.json` description is used.
- **Screenshots**: any PNGs in `assets/<namespace>/textures/gui/app_screenshots/<path>/`, sorted by file name, or override `screenshots()`. They are drawn the width of the phone screen, so portrait images around 140 pixels wide look best.

## Wallpapers

Put PNGs in `assets/<namespace>/textures/gui/wallpaper/` (a mod or a resource pack) and they appear in Settings > Wallpaper. Name them with the language key `wallpaper.<namespace>.<file name>`. They are cropped to fill the screen; the phone screens are about 3:5, so 72×120 pixel art works well.

## Contacts in Messages

If BlockSocial is installed, your mod can add its own contacts to the Messages app, next to the players. MaidLink does this for maids. Register a `MessageContacts.Source` from your client initializer, and only when `FabricLoader.getInstance().isModLoaded("blocksocial")` is true:

```java
MessageContacts.register(new MessageContacts.Source() {
    public List<MessageContacts.Contact> conversations() { ... } // contacts with a chat, for the list
    public List<MessageContacts.Contact> people() { ... }        // everyone, for "New message"
    public Screen open(Screen parent, MessageContacts.Contact contact) { ... } // your chat screen
    public int unread() { ... }                                  // added to the app's badge
});
```

A `Contact` has your own key for it, a name, an optional tag and its colour (shown after the name), a preview of the last message, its time, an unread count and an online dot. `refresh` is called when Messages opens. To make your chat look like the others, extend `SocialScreen`, use `InputBar`, and return false from `needsServer()` if it works without BlockSocial on the server.

### Calls to your contacts

Your contacts can also be called, through the same call screen, bar and keys as calls between players. Register a `PhoneCalls.Callee` that plays the other end, give your contacts call ids it `handles` (MaidLink uses `maidlink:<uuid>`), and start a call with `PhoneCalls.call(id, name, video)`, then open `new CallScreen(parent)`:

```java
PhoneCalls.register(new PhoneCalls.Callee() {
    public boolean handles(String peer) { return peer.startsWith("mymod:"); }
    public void dial(String peer, boolean video) { ... }     // it rings: later call PhoneCalls.answered(peer) or ended(peer, reason)
    public void hungUp(String peer) { ... }                  // you hung up
    public void drawFace(DrawContext ctx, String peer, int x, int y, int size) { ... }
});
```

Nothing goes through the server for these calls. Optional methods add the rest:

- `typing` and `say`: a line to type in, for contacts that can't hear the microphone (or as well as it).
- `hears`: they hear your microphone in their own way (nothing goes through the server). The call gets a mute button; check `PhoneCalls.muted()` before listening. MaidLink records with `VoiceRecorder` and sends the words to a speech-to-text service.
- `level`: how loud they are, 0 to 1, for the rings round their face on a voice call. Play their voice with `VoicePlayer.play`.
- `subtitle` and `thinking`: their answers, shown as subtitles.
- `drawVideo`: their picture, drawn wherever the call shows video: the call screen, the little window and the phone in hand. BlockPhone's `RemoteLens` gives any entity a front camera like the player's: call `RemoteLens.request(entity, 0)` every tick while talking, and `RemoteLens.draw` here.
- `noVideo`: what to say when there's no picture.

## Pointing the phone at something

`PhoneAim` (BlockPhone, client) makes a player point the phone in their hand at a spot in the world: in first person the phone is held out low towards it, and on the player model the arm reaches out to it, for anyone watching. Register an aimer that says who points where; the pose eases in and out by itself. It can also paint the screen of the phone in your hand while you point:

```java
PhoneAim.register(new PhoneAim.Aimer() {
    public Vec3d aim(PlayerEntity player) { return pointingAt(player); }   // null: not pointing
    public boolean paintScreen(DrawContext ctx, int w, int h) { ... return true; } // optional
});
```

Only players holding a phone point it. For other players, the aimer runs on each watcher's game, so send them what they need (Spy Tech sends where a hacker is pointing every half second).

