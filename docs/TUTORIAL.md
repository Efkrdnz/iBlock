# Make your own BlockPhone add-on

![The Coin Flip app from this tutorial, in hand and on the big phone](images/tutorial/coinflip.gif)

BlockPhone is open to other mods. Any Fabric mod can put an app on the phone, and players get it in the phone's **App Store** as soon as they install your mod. You don't need to change BlockPhone, ask anyone, or know anything about how the phone works inside.

In this tutorial you build **Coin Flip**, a small app that works on the big phone (with the mouse) and on the phone in hand (with the arrow keys). Flip three of the same side in a row and the phone sends you a notification and puts a red badge on the app's icon. It takes about half an hour if you have made a Fabric mod before, and a bit longer if you haven't.

At the end there is a section on **sharing your add-on**, so other players can find it.

**Contents**

1. [What you need](#1-what-you-need)
2. [Start a Fabric mod](#2-start-a-fabric-mod)
3. [Add BlockPhone](#3-add-blockphone)
4. [Icon and text](#4-icon-and-text)
5. [Register the app](#5-register-the-app)
6. [The app's state](#6-the-apps-state)
7. [The big phone screen](#7-the-big-phone-screen)
8. [The phone in hand](#8-the-phone-in-hand)
9. [Try it](#9-try-it)
10. [Going further](#10-going-further)
11. [Share your add-on](#11-share-your-add-on)

---

## 1. What you need

- **Java 21** (the JDK, not just the runtime).
- An editor for Java. **IntelliJ IDEA Community** is free and the one most Fabric modders use.
- **Minecraft 1.21.1** with **Fabric**. BlockPhone 0.1.0 is made for this version.
- The **BlockPhone** jar, `blockphone-0.1.0+1.21.1.jar`. Get it from BlockPhone's Modrinth or CurseForge page, or build it from this repository with `./gradlew :phone:build` (it lands in `phone/build/libs/`).

New to Fabric? Read the first pages of the [Fabric documentation](https://docs.fabricmc.net/develop/) ("Creating a project" and "Project structure"). This tutorial picks up from there.

## 2. Start a Fabric mod

Make an empty mod with the [Fabric template generator](https://fabricmc.net/develop/template/):

- **Mod name**: Coin Flip for BlockPhone
- **Mod id**: `coinflip`
- **Package name**: `com.example.coinflip` (use your own, such as `io.github.yourname.coinflip`)
- **Minecraft version**: 1.21.1
- Tick **Split client and common sources** off: an app lives on the client, so one source set is simpler.

Unzip it, open the folder in IntelliJ, and let Gradle finish importing.

The template made a main class (`CoinFlip.java` or similar). Delete what's inside: you will write your own below.

> **Shortcut**: the repository has a complete example add-on in [`example-app/`](https://github.com/Efkrdnz/iBlock/tree/main/example-app), the **Pinger** app. It already has everything this tutorial adds, plus an app settings page and a wallpaper. You can copy that folder and rename things instead of starting from the template. The example's code is CC0: use it however you like.

## 3. Add BlockPhone

Make a `libs` folder next to `build.gradle` and put the BlockPhone jar in it. Then add it to the `dependencies` block of `build.gradle`:

```gradle
dependencies {
    // ...the lines the template already has...

    modImplementation files("libs/blockphone-0.1.0+1.21.1.jar")
}
```

`modImplementation` lets you compile against BlockPhone and also puts it in the game when you run your mod from IntelliJ.

> When BlockPhone is on Modrinth you can use its Maven instead of a jar file. Add `maven { url = "https://api.modrinth.com/maven" }` to `repositories`, and use `modImplementation "maven.modrinth:blockphone:0.1.0+1.21.1"` (Modrinth's project slug, then the version).

Now tell Fabric your mod needs BlockPhone. In `src/main/resources/fabric.mod.json`, set the environment and the client entrypoint, and add `blockphone` to `depends`:

```json
{
  "schemaVersion": 1,
  "id": "coinflip",
  "version": "${version}",
  "name": "Coin Flip for BlockPhone",
  "description": "A coin-flip app for BlockPhone.",
  "authors": ["You"],
  "license": "MIT",
  "environment": "client",
  "entrypoints": {
    "client": ["com.example.coinflip.CoinFlip"]
  },
  "depends": {
    "fabricloader": ">=0.16.0",
    "minecraft": "~1.21.1",
    "java": ">=21",
    "fabric-api": "*",
    "blockphone": "*"
  }
}
```

- `"environment": "client"`: Coin Flip runs only on the player's computer, so a server doesn't need it. (If your app saves things in the world or talks to the server, use `"*"`. See [Going further](#10-going-further).)
- `"blockphone": "*"`: Fabric refuses to start without BlockPhone and tells the player why, instead of crashing.

## 4. Icon and text

**Icon.** Draw a **16×16 PNG**. The phone draws it at twice the size, so make it pixel art with a coloured background, like the built-in apps. Save it as:

```
src/main/resources/assets/coinflip/textures/gui/app/coinflip.png
```

**Text.** Every word the player sees goes in a language file, so the app can be translated. Create `src/main/resources/assets/coinflip/lang/en_us.json`:

```json
{
  "app.coinflip.coinflip": "Coin Flip",
  "app.coinflip.coinflip.description": "Flip a coin on your phone. Three in a row and you get a notification.",
  "coinflip.heads": "Heads",
  "coinflip.tails": "Tails",
  "coinflip.flip": "Flip!",
  "coinflip.score": "Heads: %s   Tails: %s",
  "coinflip.hand_hint": "Enter: flip",
  "coinflip.streak.title": "Three in a row!",
  "coinflip.streak.heads": "Heads, heads, heads.",
  "coinflip.streak.tails": "Tails, tails, tails."
}
```

The key `app.<mod id>.<app name>.description` is special: the App Store shows it on your app's page.

## 5. Register the app

This is the class Fabric runs when the game starts (the `client` entrypoint above). It tells BlockPhone about your app.

`src/main/java/com/example/coinflip/CoinFlip.java`:

```java
package com.example.coinflip;

import io.github.efkrdnz.blockphone.client.api.PhoneApps;
import net.fabricmc.api.ClientModInitializer;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

public class CoinFlip implements ClientModInitializer {
    public static final String MOD_ID = "coinflip";
    public static final Identifier APP_ID = Identifier.of(MOD_ID, "coinflip");

    @Override
    public void onInitializeClient() {
        PhoneApps.builder(APP_ID, Text.translatable("app.coinflip.coinflip"),
                        Identifier.of(MOD_ID, "textures/gui/app/coinflip.png"))
                .screen(CoinFlipScreen::new)          // the big phone (right-click)
                .handheld(CoinFlipHandheldView::new)  // the phone in hand (arrow keys)
                .badge(() -> Coin.unseenStreaks)      // red number on the icon
                .notifications()                      // lists the app in Settings > Notifications
                .register();
    }
}
```

What each line does:

- **`builder(id, name, icon)`**: the app's id, its name under the icon, and the icon texture. Use your mod id as the id's namespace (the part before the `:`). The App Store uses it to show your mod's name, authors and version.
- **`.screen(...)`**: what opens when the player taps the icon on the big phone. Required.
- **`.handheld(...)`**: what the phone shows when the player holds it and picks your app with the arrow keys. Optional, but players like it.
- **`.badge(...)`**: a number for the red badge on the icon. It is asked for every frame, so return a value you already have; don't do slow work there. Return 0 for no badge.
- **`.notifications()`**: say this if your app posts notifications, so the player can turn them off for your app in Settings.

There are more options, such as `.settings(...)` for your own page in Settings > Apps and `.available(...)` to hide the app until it's unlocked. They're listed in the [API reference](ADDONS.md).

## 6. The app's state

Both screens need the same data: which side the coin shows, the score, and the streak. Keep it in one place.

`src/main/java/com/example/coinflip/Coin.java`:

```java
package com.example.coinflip;

import io.github.efkrdnz.blockphone.client.api.PhoneNotifications;
import net.minecraft.text.Text;
import net.minecraft.util.math.random.Random;

/** The app's state: what the coin last showed, the score and the current streak. */
final class Coin {
    private static final Random RANDOM = Random.create();

    static boolean heads = true;
    static int headsCount;
    static int tailsCount;
    static int streak;
    /** Streaks of three the player hasn't looked at yet: the badge. */
    static int unseenStreaks;

    private Coin() {
    }

    static void flip() {
        boolean result = RANDOM.nextBoolean();
        streak = result == heads ? streak + 1 : 1;
        heads = result;
        if (heads) {
            headsCount++;
        } else {
            tailsCount++;
        }
        if (streak == 3) {
            unseenStreaks++;
            PhoneNotifications.post(CoinFlip.APP_ID,
                    Text.translatable("coinflip.streak.title"),
                    Text.translatable(heads ? "coinflip.streak.heads" : "coinflip.streak.tails"));
        }
    }

    static Text face() {
        return Text.translatable(heads ? "coinflip.heads" : "coinflip.tails");
    }
}
```

**`PhoneNotifications.post`** shows a pop-up with your app's icon and plays the phone's chime. It returns `false` if the player turned your notifications off or has Do Not Disturb on. You don't need to check for that yourself.

This state is lost when the game closes. That's fine for a coin. To keep data, save it to a file in `FabricLoader.getInstance().getConfigDir()`, or on the server if it belongs to a world (see [Going further](#10-going-further)).

## 7. The big phone screen

BlockPhone gives you screens that already look like the phone: the phone's body, the status bar with the clock, and a title bar in your app's colour. `ScrollingAppScreen` also scrolls, so you never have to worry about running out of room.

`src/main/java/com/example/coinflip/CoinFlipScreen.java`:

```java
package com.example.coinflip;

import io.github.efkrdnz.blockphone.client.screen.PixelButton;
import io.github.efkrdnz.blockphone.client.screen.ScrollingAppScreen;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

/** The app on the big phone. */
public class CoinFlipScreen extends ScrollingAppScreen {
    static final int GOLD = 0xFFE0A82E;

    public CoinFlipScreen(Screen home) {
        super(Text.translatable("app.coinflip.coinflip"), home, GOLD);
        Coin.unseenStreaks = 0; // the player is looking now: clear the badge
    }

    @Override
    protected int renderScrolled(DrawContext ctx, int left, int top, int width, int mouseX, int mouseY) {
        int y = top + 12;

        // The coin: a gold square with the face written on it.
        int size = 40;
        int coinX = left + (width - size) / 2;
        ctx.fill(coinX, y, coinX + size, y + size, GOLD);
        Text face = Coin.face();
        ctx.drawText(textRenderer, face, coinX + (size - textRenderer.getWidth(face)) / 2, y + 16, 0xFF5A3A00, false);
        y += size + 10;

        // The Flip button. hit() makes the area clickable, wherever it scrolled to.
        PixelButton button = new PixelButton(left + 8, y, width - 16, 14);
        button.draw(ctx, textRenderer, Text.translatable("coinflip.flip"), GOLD, mouseX, mouseY);
        hit(button.x(), button.y(), button.width(), button.height(), Coin::flip);
        y += 22;

        y += drawWrapped(ctx, Text.translatable("coinflip.score", Coin.headsCount, Coin.tailsCount),
                left + 6, y, width - 12, MUTED);
        return y - top + 6; // how tall the content is, for scrolling
    }
}
```

How it works:

- The constructor gets the **home screen**, so the back button and Escape return to it. The last argument is your app's colour, for the title bar.
- **`renderScrolled`** is called every frame. Draw from `top` down, inside `left` and `width`. Return how tall your content was: the screen scrolls when it's taller than the phone.
- **`hit(x, y, w, h, action)`**: while you draw something clickable, say what happens when it's clicked. You don't write any `mouseClicked` code, and clicks still land in the right place after scrolling.
- **`PixelButton`**, **`drawWrapped`**, **`TEXT`** and **`MUTED`** are there so your app looks like the rest of the phone. `drawWrapped` breaks long text into lines and returns the height it used.

Want a different layout? Extend `AppScreen` (title bar, no scrolling) or `PhoneScreen` (the whole screen, no title bar) instead.

## 8. The phone in hand

When the player holds the phone, its screen is live in their hand, and they use apps with the arrow keys, **Enter** and **Backspace**. A `HandheldView` is what your app shows there.

`src/main/java/com/example/coinflip/CoinFlipHandheldView.java`:

```java
package com.example.coinflip;

import io.github.efkrdnz.blockphone.client.api.HandheldView;
import io.github.efkrdnz.blockphone.client.api.PhoneNav;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;

/** The app on the phone in hand: Enter flips. Drawn at 1:1 pixels into a small texture. */
public class CoinFlipHandheldView implements HandheldView {
    public CoinFlipHandheldView() {
        Coin.unseenStreaks = 0;
    }

    @Override
    public void render(DrawContext ctx, int width, int height) {
        var font = MinecraftClient.getInstance().textRenderer;
        ctx.fill(0, 0, width, height, 0xFF2A2010);
        Text face = Coin.face();
        ctx.drawText(font, face, (width - font.getWidth(face)) / 2, height / 2 - 12, 0xFFE0A82E, true);
        Text hint = Text.translatable("coinflip.hand_hint");
        ctx.drawText(font, hint, (width - font.getWidth(hint)) / 2, height - 14, 0xFFA09070, false);
    }

    @Override
    public boolean onNavigate(PhoneNav nav) {
        if (nav == PhoneNav.SELECT) {
            Coin.flip();
            return true;
        }
        return false; // let Backspace (BACK) close the app
    }
}
```

Things to know:

- The view is drawn into a **small texture**, about 90×140 pixels, that is shown on the 3D phone. Draw at 1:1, keep text short, and use strong contrast: it's seen small and at an angle.
- `render` runs 20 times a second, not every frame. Keep it light.
- **`onNavigate`** gets `UP`, `DOWN`, `LEFT`, `RIGHT`, `SELECT` (Enter) and `BACK` (Backspace). Return `true` when you used the key. Return `false` for `BACK` so the phone goes back to its home screen.
- Right-clicking with the phone in hand opens the big phone, so players can switch to your full screen whenever they like.

## 9. Try it

Run the game from IntelliJ (the **Minecraft Client** run configuration), or from a terminal:

```bash
./gradlew runClient
```

Make a world. New players get a free phone; otherwise craft one, or take it from the BlockPhone tab in creative mode.

1. **Phone in hand**: hold the phone and press the arrow keys until **Coin Flip** is picked, then press Enter. Press Enter to flip.
2. **Big phone**: right-click. Tap **Coin Flip** on the home screen and press **Flip!** a few times. Three of a kind in a row shows a notification, and a badge if you weren't looking.
3. **App Store**: open it from the home screen. Coin Flip is listed with your description and your mod's name. Players can hide or show it on their home screen there.

**If something's wrong:**

| What you see | Why |
|---|---|
| The game won't start: "requires blockphone" | The BlockPhone jar isn't in `libs/`, or the file name in `build.gradle` doesn't match. |
| No Coin Flip on the phone | The `client` entrypoint in `fabric.mod.json` doesn't name your class, or `register()` is missing at the end of the builder. |
| A pink and black icon | The PNG isn't at `assets/coinflip/textures/gui/app/coinflip.png`, or the path in the builder is different. |
| Text shows as `coinflip.flip` | A typo in a language key, or `en_us.json` isn't valid JSON. |
| The button doesn't react | `hit(...)` must be called **while drawing**, every frame, inside `renderScrolled`. |

Then build the jar you'll share:

```bash
./gradlew build
```

It's in `build/libs/` (use the one without `-sources`).

## 10. Going further

The [API reference](ADDONS.md) lists everything, with short notes. These are the ideas people reach for next.

**App Store page.** Add screenshots: PNGs in `assets/<mod id>/textures/gui/app_screenshots/<app name>/`, about 140 pixels wide and upright. They show on your app's page in the order of their file names.

**A settings page.** Call `.settings(parent -> new MySettingsScreen(parent))` on the builder and your app gets its own page in Settings > Apps. [`PingerSettingsScreen`](https://github.com/Efkrdnz/iBlock/blob/main/example-app/src/main/java/io/github/efkrdnz/blockphone/example/PingerSettingsScreen.java) is a short example.

**Wallpapers.** You don't need any code: put PNGs in `assets/<mod id>/textures/gui/wallpaper/` and name them in your language file with `wallpaper.<mod id>.<file name>`. About 72×120 pixels works well. A resource pack can add wallpapers the same way.

**Photos and videos.** `GalleryScreen.picker(parent, title, onPick)` lets the player choose one of their photos for your app, such as a profile picture or something to print. `GalleryScreen.mediaPicker(...)` can offer videos too.

**Ringing.** If your app takes calls or needs attention, `PhoneRingtones.startRinging()` rings with the ringtone the player picked, and `stopRinging()` stops it. It stays silent with Do Not Disturb on.

**A sideways app.** A `HandheldView` can return `true` from `landscape()` to turn the phone in hand sideways, for games and videos.

**Data that belongs to a world.** Coin Flip forgets everything when the game closes, and every player has their own coin. Apps like a shared message board, a shop or a bank need the **server**: it keeps the data in the world's save, and every player sees the same thing. The add-ons in this repository all work this way, and their code is a good place to start:

- [`BankData`](https://github.com/Efkrdnz/iBlock/blob/main/bank/src/main/java/io/github/efkrdnz/blockbank/server/BankData.java) keeps data in the world save with Minecraft's `PersistentState`.
- [`BankPayloads`](https://github.com/Efkrdnz/iBlock/blob/main/bank/src/main/java/io/github/efkrdnz/blockbank/net/BankPayloads.java) and [`BankClient`](https://github.com/Efkrdnz/iBlock/blob/main/bank/src/main/java/io/github/efkrdnz/blockbank/client/BankClient.java) send requests from the phone to the server and answers back, with Fabric's networking API.
- Check everything on the server: never trust a number the client sends you.

A mod like this must be installed on the server too: set `"environment": "*"` in `fabric.mod.json`, add a `main` entrypoint for the server side, and say so on your mod's page. Test it on a dedicated server, not only in single player.

**Building on other add-ons.** Your add-on can use another add-on as well as BlockPhone. For example, BlockCasino uses BlockBank for money. A server-side mod with BlockBank installed can take or give money with `BankServer.change(server, playerUuid, amount, kind, party, note)`, which refuses (returning `false`) if the player can't afford it. Add the other mod to `depends` the same way you added `blockphone`.

**Good habits.**

- Use **your own** mod id in every id, language key and texture path, so nothing clashes with other add-ons.
- **Don't put BlockPhone inside your jar** and don't upload it with your mod. Players install it themselves, from its own page.
- Make everything translatable, even if you only write English.
- Keep apps to the phone screen's size. If something doesn't fit, let it scroll rather than spill over the phone.

## 11. Share your add-on

Made something? Let people play it.

**Publish it.** Upload your jar to [Modrinth](https://modrinth.com) or [CurseForge](https://www.curseforge.com/minecraft), as a Fabric mod for 1.21.1. On the upload page:

- Mark **BlockPhone** (and Fabric API) as a **required dependency**, so the launcher installs it and players know it's needed.
- Say **client** if your app only runs on the player's computer, or **client and server** if the server needs it too.
- Put a GIF or screenshots at the top. Show the app on the phone: players want to see it before they install it.
- Name it so it's clearly yours: "Coin Flip for BlockPhone" is good. Please don't name your mod just "BlockPhone something", which makes it look official.
- Pick a license for your code. MIT is a common, simple choice.

**Add it to the list.** We keep a list of add-ons made by players: [Community add-ons](COMMUNITY_ADDONS.md). To get yours listed:

- [Open an issue with the "Share an add-on" form](https://github.com/Efkrdnz/iBlock/issues/new?template=share-addon.yml). It asks for the name, a link, what it does and which versions it works with. Or
- Open a pull request that adds a line to [COMMUNITY_ADDONS.md](COMMUNITY_ADDONS.md).

**Ask for help.** Stuck, or BlockPhone is missing something your app needs? [Open an issue](https://github.com/Efkrdnz/iBlock/issues/new) and say what you're making. New API is added when add-on makers need it.

Have fun, and we're looking forward to seeing what you make.
