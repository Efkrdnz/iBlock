package io.github.efkrdnz.blockphone.client.browser.cef;

import com.cinemamod.mcef.MCEF;
import com.cinemamod.mcef.MCEFBrowser;
import com.mojang.blaze3d.systems.RenderSystem;
import io.github.efkrdnz.blockphone.BlockPhone;
import io.github.efkrdnz.blockphone.client.browser.BrowserData;
import io.github.efkrdnz.blockphone.client.browser.ShareTarget;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Vector;
import java.util.concurrent.CopyOnWriteArrayList;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.texture.AbstractTexture;
import net.minecraft.resource.ResourceManager;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.Util;
import org.cef.browser.CefBrowser;
import org.cef.browser.CefFrame;
import org.cef.CefSettings;
import org.cef.callback.CefContextMenuParams;
import org.cef.callback.CefFileDialogCallback;
import org.cef.callback.CefMenuModel;
import org.cef.handler.CefContextMenuHandlerAdapter;
import org.cef.handler.CefDialogHandler;
import org.cef.handler.CefDisplayHandlerAdapter;
import org.cef.handler.CefLifeSpanHandlerAdapter;
import org.cef.handler.CefLoadHandler;
import org.cef.handler.CefLoadHandlerAdapter;
import org.cef.handler.CefRequestHandlerAdapter;
import org.cef.handler.CefResourceRequestHandler;
import org.cef.handler.CefResourceRequestHandlerAdapter;
import org.cef.misc.BoolRef;
import org.cef.network.CefCookieManager;
import org.cef.network.CefRequest;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL11;

/**
 * The phone's browser tabs. They keep running while the Browser is closed, so a video plays on
 * in the phone in your hand and pages are as you left them when you come back. Leaving the world
 * closes the pages; the tabs and their addresses are kept and load again when shown. The static
 * methods without a tab work on the current one.
 */
public final class PhoneBrowser {
    public static final int MAX_TABS = 8;
    /** Chrome on Android, so sites send their phone version. */
    private static final String MOBILE_AGENT = "Mozilla/5.0 (Linux; Android 14; BlockPhone) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36";
    /**
     * Sent when sites are asked for their computer version. MCEF's own User-Agent names no
     * known browser, which some sites turn away, so this is a plain Chrome one for this
     * computer's system.
     */
    private static final String DESKTOP_AGENT = "Mozilla/5.0 (" + desktopPlatform() + ") AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36";
    /** The current tab's page as a texture, for the phone in hand. */
    public static final Identifier TEXTURE = BlockPhone.id("browser_page");
    private static boolean textureRegistered;
    private static boolean handlersAdded;

    private static final List<BrowserTab> TABS = new CopyOnWriteArrayList<>();
    private static int current;
    /** How long a file waits to be asked for after "Post" was pressed in the gallery. */
    private static final long SHARE_MS = 20 * 60 * 1000L;

    /** A photo or video from the gallery, handed to the next upload {@code tab} asks for. */
    private record PendingShare(BrowserTab tab, Path file, boolean video, ShareTarget target, long until) {
    }

    @Nullable
    private static PendingShare share;

    private PhoneBrowser() {
    }

    /** Whether Chromium has started; on first launch MCEF downloads it, which takes a while. */
    public static boolean ready() {
        return MCEF.isInitialized();
    }

    // ---- tabs ----

    public static BrowserTab tab() {
        if (TABS.isEmpty()) {
            TABS.add(new BrowserTab());
            current = 0;
        }
        return TABS.get(Math.min(current, TABS.size() - 1));
    }

    public static List<BrowserTab> tabs() {
        tab();
        return Collections.unmodifiableList(TABS);
    }

    public static int currentIndex() {
        tab();
        return current;
    }

    public static boolean canOpenTab() {
        return TABS.size() < MAX_TABS;
    }

    /** Opens a new tab on the start page and switches to it. */
    public static BrowserTab newTab() {
        BrowserTab tab = new BrowserTab();
        tab.tall = tab().tall;
        add(tab);
        return tab;
    }

    private static void add(BrowserTab tab) {
        if (!canOpenTab()) {
            // Full: the oldest tab that is not the current one makes room.
            int victim = current == 0 ? 1 : 0;
            TABS.get(victim).close();
            TABS.remove(victim);
            if (current > victim) {
                current--;
            }
        }
        tab().pauseMedia();
        TABS.add(current + 1, tab);
        current++;
    }

    public static void select(int index) {
        if (index < 0 || index >= TABS.size() || index == current) {
            return;
        }
        tab().pauseMedia();
        current = index;
        tab().restore();
    }

    public static void closeTab(int index) {
        if (index < 0 || index >= TABS.size()) {
            return;
        }
        TABS.get(index).close();
        TABS.remove(index);
        if (current > index || current >= TABS.size()) {
            current = Math.max(0, current - 1);
        }
        tab();
    }

    private static @Nullable BrowserTab find(CefBrowser b) {
        for (BrowserTab tab : TABS) {
            if (tab.browser != null && tab.browser == b) {
                return tab;
            }
        }
        return null;
    }

    // ---- posting from the gallery ----

    /**
     * Opens {@code target} in a new tab, as the computer site, with {@code file} ready: the
     * next time that page asks for a file to upload, it gets this one without the picker.
     */
    static void share(Path file, ShareTarget target) {
        BrowserTab tab = new BrowserTab(target.url(), false);
        tab.desktop = true;
        tab.copySize(tab());
        add(tab);
        tab.load(target.url());
        boolean video = file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".mp4");
        share = new PendingShare(tab, file, video, target, Util.getMeasuringTimeMs() + SHARE_MS);
    }

    /** The hint to show over {@code tab} while it has a video waiting, or null. */
    static @Nullable Text shareHint(BrowserTab tab) {
        PendingShare pending = pendingFor(tab);
        return pending == null ? null : Text.translatable(pending.target().hintKey(),
                Text.translatable(pending.video() ? "browser.blockphone.share_kind.video" : "browser.blockphone.share_kind.photo"));
    }

    static void cancelShare() {
        share = null;
    }

    private static @Nullable PendingShare pendingFor(BrowserTab tab) {
        PendingShare pending = share;
        if (pending == null || pending.tab() != tab || !TABS.contains(tab) || Util.getMeasuringTimeMs() > pending.until()) {
            return null;
        }
        return pending;
    }

    /**
     * Hands the waiting file to a page that asked for one, if it is the page it waits for and
     * the upload takes that kind of file.
     */
    private static boolean handOver(@Nullable BrowserTab tab, boolean photos, boolean videos, CefFileDialogCallback callback) {
        PendingShare pending = tab == null ? null : pendingFor(tab);
        if (pending == null || !(pending.video() ? videos : photos) || !Files.isRegularFile(pending.file())) {
            return false;
        }
        if (!FileDialogFix.ensure()) {
            return false; // The picker says why.
        }
        share = null;
        callback.Continue(new Vector<>(List.of(pending.file().toAbsolutePath().toString())));
        BlockPhone.LOGGER.info("Handed {} to {}", pending.file().getFileName(), pending.target().label());
        return true;
    }

    // ---- the current tab ----

    public static boolean exists() {
        return tab().browser != null;
    }

    public static String url() {
        return tab().url;
    }

    public static String title() {
        return tab().title();
    }

    public static boolean loading() {
        return tab().loading;
    }

    public static boolean canGoBack() {
        return tab().browser != null && tab().canGoBack;
    }

    public static boolean canGoForward() {
        return tab().browser != null && tab().canGoForward;
    }

    public static @Nullable String error() {
        return tab().error;
    }

    public static void load(String address) {
        tab().load(address);
    }

    public static void restore() {
        tab().restore();
    }

    public static int pixelWidth() {
        return tab().width;
    }

    public static int pixelHeight() {
        return tab().height;
    }

    public static @Nullable MCEFBrowser browser() {
        return tab().browser;
    }

    public static void resize(int pixelWidth, int pixelHeight) {
        tab().resize(pixelWidth, pixelHeight);
    }

    public static void goBack() {
        if (tab().browser != null) {
            tab().browser.goBack();
        }
    }

    public static void goForward() {
        if (tab().browser != null) {
            tab().browser.goForward();
        }
    }

    public static void reloadOrStop() {
        tab().reloadOrStop();
    }

    /**
     * The Browser was put away with the page carrying on in your hand: the page keeps focus
     * (keys only reach it from the Browser anyway), and whatever was playing when it was put
     * away plays on, as some sites pause videos when their window loses focus.
     */
    static void keepPlaying() {
        BrowserTab tab = tab();
        if (tab.browser != null) {
            tab.browser.setFocus(true);
            tab.script("setTimeout(()=>{(window.__blockphonePlaying||[]).forEach(m=>{if(m.isConnected&&m.paused&&!m.ended)"
                    + "m.play().catch(()=>{})});window.__blockphonePlaying=null},250)");
        }
    }

    /** Remembers what the page is playing, for {@link #keepPlaying}. */
    static void notePlaying() {
        tab().script("window.__blockphonePlaying=[...document.querySelectorAll('video,audio')].filter(m=>!m.paused&&!m.ended)");
    }

    /** Keys stop going to the page; it keeps playing. */
    public static void unfocus() {
        if (tab().browser != null) {
            tab().browser.setFocus(false);
        }
    }

    /** Plays or pauses the page's video, if it has one. */
    public static void togglePlay() {
        tab().script("(()=>{const v=[...document.querySelectorAll('video')].find(v=>v.currentTime>0&&!v.paused)"
                + "||[...document.querySelectorAll('video')].find(v=>v.currentTime>0)||document.querySelector('video');"
                + "if(v){v.paused?v.play():v.pause();}})()");
    }

    public static boolean draw(DrawContext ctx, int x, int y, int w, int h) {
        return tab().draw(ctx, x, y, w, h, 1, 1);
    }

    /** The current page as a texture, or null before it has drawn anything. */
    public static @Nullable Identifier texture() {
        if (tab().textureId() == 0) {
            return null;
        }
        if (!textureRegistered) {
            textureRegistered = true;
            MinecraftClient.getInstance().getTextureManager().registerTexture(TEXTURE, new PageTexture());
        }
        return TEXTURE;
    }

    /** Points the texture manager at the current tab's texture; smooth, as it is shown smaller. */
    private static final class PageTexture extends AbstractTexture {
        @Override
        public int getGlId() {
            return tab().textureId();
        }

        @Override
        public void clearGlId() {
            // MCEF owns the GL texture.
        }

        @Override
        public void load(ResourceManager manager) {
        }

        @Override
        public void bindTexture() {
            RenderSystem.bindTexture(getGlId());
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        }
    }

    /** Closes every page (leaving the world); the tabs stay and load again when shown. */
    public static void close() {
        TABS.forEach(BrowserTab::close);
    }

    /** Signs out of every site: deletes all cookies. */
    public static void clearCookies() {
        if (ready()) {
            CefCookieManager manager = CefCookieManager.getGlobalManager();
            if (manager != null) {
                manager.deleteCookies("", "");
            }
        }
    }

    static void addHandlers() {
        if (handlersAdded) {
            return;
        }
        handlersAdded = true;
        MinecraftClient client = MinecraftClient.getInstance();
        MCEF.getClient().addDisplayHandler(new CefDisplayHandlerAdapter() {
            @Override
            public void onAddressChange(CefBrowser b, CefFrame frame, String address) {
                if (frame == null || frame.isMain()) {
                    client.execute(() -> {
                        BrowserTab tab = find(b);
                        if (tab != null) {
                            tab.url = address;
                        }
                    });
                }
            }

            @Override
            public boolean onConsoleMessage(CefBrowser b, CefSettings.LogSeverity level, String message, String source, int line) {
                if (message == null || !message.startsWith(MEDIA_PREFIX) || !isOurs(b)) {
                    return false;
                }
                JsonObject found;
                try {
                    found = JsonParser.parseString(message.substring(MEDIA_PREFIX.length())).getAsJsonObject();
                } catch (RuntimeException e) {
                    return true;
                }
                client.execute(() -> {
                    BrowserTab tab = find(b);
                    if (tab != null) {
                        BrowserScreen.mediaMenu(tab, text(found, "img"), text(found, "video"), text(found, "link"));
                    }
                });
                return true;
            }

            @Override
            public void onTitleChange(CefBrowser b, String newTitle) {
                client.execute(() -> {
                    BrowserTab tab = find(b);
                    if (tab != null) {
                        tab.title = newTitle;
                        BrowserData.titled(tab.url, newTitle);
                    }
                });
            }
        });
        MCEF.getClient().addLoadHandler(new CefLoadHandlerAdapter() {
            @Override
            public void onLoadingStateChange(CefBrowser b, boolean isLoading, boolean back, boolean forward) {
                client.execute(() -> {
                    BrowserTab tab = find(b);
                    if (tab != null) {
                        tab.loading = isLoading;
                        tab.canGoBack = back;
                        tab.canGoForward = forward;
                        if (isLoading) {
                            tab.error = null;
                            tab.zoom = Double.NaN;
                            tab.applyZoom();
                        }
                    }
                });
            }

            @Override
            public void onLoadStart(CefBrowser b, CefFrame frame, CefRequest.TransitionType type) {
                // As early as possible, before the page's own scripts look.
                if (frame.isMain() && isOurs(b)) {
                    frame.executeJavaScript(ALWAYS_VISIBLE_SCRIPT, "", 0);
                    frame.executeJavaScript(MEDIA_SCRIPT, "", 0);
                }
            }

            @Override
            public void onLoadEnd(CefBrowser b, CefFrame frame, int status) {
                if (frame.isMain()) {
                    String address = frame.getURL();
                    client.execute(() -> {
                        BrowserTab tab = find(b);
                        if (tab != null) {
                            // Chromium keeps zoom per site, so each new site needs it again.
                            tab.zoom = Double.NaN;
                            tab.applyZoom();
                            tab.script(NEW_WINDOW_SCRIPT);
                            tab.script(ALWAYS_VISIBLE_SCRIPT);
                            tab.script(MEDIA_SCRIPT);
                            BrowserData.visited(address, tab.title);
                        }
                    });
                }
            }

            @Override
            public void onLoadError(CefBrowser b, CefFrame frame, CefLoadHandler.ErrorCode code, String text, String failedUrl) {
                // ERR_ABORTED is a page replaced by another before it finished: not a failure.
                if (frame.isMain() && code != CefLoadHandler.ErrorCode.ERR_ABORTED) {
                    client.execute(() -> {
                        BrowserTab tab = find(b);
                        if (tab != null) {
                            tab.error = text == null || text.isEmpty() ? code.name() : text;
                        }
                    });
                }
            }
        });
        // MCEF does not use these handlers itself; other mods' browsers are left as they were.
        MCEF.getClient().getHandle().addLifeSpanHandler(new CefLifeSpanHandlerAdapter() {
            @Override
            public boolean onBeforePopup(CefBrowser b, CefFrame frame, String target, String name) {
                if (find(b) == null) {
                    return false;
                }
                // Links that want a new window open in a new tab.
                client.execute(() -> openFrom(b, target));
                return true;
            }
        });
        // Sites asking for a file to upload get the phone's gallery instead of the
        // computer's file chooser (which a page drawn off screen cannot show anyway).
        MCEF.getClient().getHandle().addDialogHandler((b, mode, title, defaultPath, accept, callback) -> {
            if (!isOurs(b) || mode == CefDialogHandler.FileDialogMode.FILE_DIALOG_SAVE) {
                return false;
            }
            boolean[] kinds = acceptedKinds(accept);
            client.execute(() -> {
                if (!handOver(find(b), kinds[0], kinds[1], callback)) {
                    BrowserScreen.pickFile(kinds[0], kinds[1], callback);
                }
            });
            return true;
        });
        // Right-clicking the page shows the phone's own menu (see MEDIA_SCRIPT), not Chromium's,
        // which a page drawn off screen cannot show anyway.
        MCEF.getClient().addContextMenuHandler(new CefContextMenuHandlerAdapter() {
            @Override
            public void onBeforeContextMenu(CefBrowser b, CefFrame frame, CefContextMenuParams params, CefMenuModel model) {
                if (isOurs(b)) {
                    model.clear();
                }
            }
        });
        BrowserDownloads.register(MCEF.getClient().getHandle());
        CefResourceRequestHandler mobile = new CefResourceRequestHandlerAdapter() {
            @Override
            public boolean onBeforeResourceLoad(CefBrowser b, CefFrame frame, CefRequest request) {
                request.setHeaderByName("User-Agent", MOBILE_AGENT, true);
                return false;
            }
        };
        CefResourceRequestHandler computer = new CefResourceRequestHandlerAdapter() {
            @Override
            public boolean onBeforeResourceLoad(CefBrowser b, CefFrame frame, CefRequest request) {
                request.setHeaderByName("User-Agent", DESKTOP_AGENT, true);
                return false;
            }
        };
        MCEF.getClient().getHandle().addRequestHandler(new CefRequestHandlerAdapter() {
            @Override
            public boolean onBeforeBrowse(CefBrowser b, CefFrame frame, CefRequest request, boolean userGesture,
                                          boolean isRedirect) {
                // The page script below sends new windows here, as this build of Chromium does
                // not always ask about them.
                String address = request.getURL();
                if (address != null && address.startsWith(NEW_TAB) && isOurs(b)) {
                    String target = URLDecoder.decode(address.substring(NEW_TAB.length()), StandardCharsets.UTF_8);
                    client.execute(() -> openFrom(b, target));
                    return true;
                }
                return false;
            }

            @Override
            public CefResourceRequestHandler getResourceRequestHandler(CefBrowser b, CefFrame frame, CefRequest request,
                    boolean navigation, boolean download, String initiator, BoolRef disableDefault) {
                BrowserTab tab = findAnyThread(b);
                if (tab == null) {
                    return null;
                }
                return BrowserData.mobile() && !tab.desktop ? mobile : computer;
            }
        });
        BlockPhone.LOGGER.info("BlockPhone browser ready");
    }

    private static String desktopPlatform() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (os.contains("win")) {
            return "Windows NT 10.0; Win64; x64";
        }
        if (os.contains("mac")) {
            return "Macintosh; Intel Mac OS X 10_15_7";
        }
        return "X11; Linux x86_64";
    }

    /** Opens a page a tab asked to show in a new window, in a new tab next to it. */
    static void openFrom(CefBrowser b, @Nullable String target) {
        BrowserTab opener = find(b);
        if (opener == null || target == null || target.isEmpty() || target.startsWith("javascript:")) {
            return;
        }
        BrowserTab tab = new BrowserTab(target, opener.tall);
        tab.desktop = opener.desktop;
        tab.copySize(opener);
        if (TABS.get(current) == opener) {
            add(tab);
        } else {
            TABS.add(tab);
        }
        tab.load(target);
        BrowserScreen.tabOpened();
    }

    /**
     * Run in each page: links that open a new window, and window.open, go to {@link #NEW_TAB}
     * with the address, which opens it in a new tab.
     */
    static final String NEW_WINDOW_SCRIPT = "(()=>{if(window.__blockphone)return;window.__blockphone=1;"
            + "const go=u=>{try{u=new URL(u,location.href).href}catch(e){return}location.href='" + "https://blockphone-new-tab.invalid/#"
            + "'+encodeURIComponent(u)};"
            + "document.addEventListener('click',e=>{const a=e.target&&e.target.closest&&e.target.closest('a[target]');"
            + "if(a&&a.href&&!['_self','_top','_parent',''].includes(a.target)&&e.button===0){e.preventDefault();e.stopPropagation();go(a.href)}},true);"
            + "window.open=function(u){if(u)go(u);return null};})()";
    private static final String NEW_TAB = "https://blockphone-new-tab.invalid/#";

    /**
     * Run in each page: it is always shown and focused, as far as it can tell. The page is on
     * the phone's screen even with the Browser put away, but sites such as Instagram pause
     * Reels when their window is hidden or loses focus.
     */
    static final String ALWAYS_VISIBLE_SCRIPT = "(()=>{if(window.__blockphoneVisible)return;window.__blockphoneVisible=1;"
            + "try{const d=Document.prototype;"
            + "Object.defineProperty(d,'hidden',{configurable:true,get:()=>false});"
            + "Object.defineProperty(d,'webkitHidden',{configurable:true,get:()=>false});"
            + "Object.defineProperty(d,'visibilityState',{configurable:true,get:()=>'visible'});"
            + "Object.defineProperty(d,'webkitVisibilityState',{configurable:true,get:()=>'visible'});"
            + "d.hasFocus=function(){return true};}catch(e){}"
            + "const stop=e=>{if(e.target===window||e.target===document)e.stopImmediatePropagation()};"
            + "window.addEventListener('blur',stop,true);"
            + "document.addEventListener('visibilitychange',stop,true);"
            + "document.addEventListener('webkitvisibilitychange',stop,true);})()";

    private static final String MEDIA_PREFIX = "__blockphone_media__";

    /**
     * Run in each page: on a right-click, finds the picture, video and link under the mouse,
     * looking through the see-through layers sites such as Instagram put over their pictures,
     * and tells the game through the console.
     */
    static final String MEDIA_SCRIPT = "(()=>{if(window.__blockphoneMedia)return;window.__blockphoneMedia=1;"
            + "const log=console.log.bind(console);"
            + "const abs=u=>{try{return new URL(u,location.href).href}catch(e){return ''}};"
            + "const bg=el=>{try{const m=getComputedStyle(el).backgroundImage.match(/url\\([\"']?(.*?)[\"']?\\)/);return m?abs(m[1]):''}catch(e){return ''}};"
            + "window.addEventListener('contextmenu',e=>{let img='',video='',link='';"
            + "const els=document.elementsFromPoint(e.clientX,e.clientY).slice(0,12);"
            + "for(const el of els){"
            + "if(!link&&el.closest){const a=el.closest('a[href]');if(a)link=a.href}"
            + "if(!video&&el.tagName==='VIDEO'){video=el.currentSrc||el.src||'';"
            + "if(!video){const s=el.querySelector('source[src]');if(s)video=s.src}"
            + "if(!img&&el.poster)img=abs(el.poster)}"
            + "if(!img&&el.tagName==='IMG')img=el.currentSrc||el.src||'';"
            + "if(!img&&el.tagName!=='HTML'&&el.tagName!=='BODY'){const u=bg(el);if(u)img=u}"
            + "if(img&&video)break}"
            + "log('" + MEDIA_PREFIX + "'+JSON.stringify({img,video,link}))},true)})()";

    private static String text(JsonObject json, String key) {
        return json.has(key) && json.get(key).isJsonPrimitive() ? json.get(key).getAsString() : "";
    }

    /** Called on Chromium's threads: compares without touching the list's order. */
    private static boolean isOurs(CefBrowser b) {
        return findAnyThread(b) != null;
    }

    @Nullable
    static BrowserTab findAnyThread(CefBrowser b) {
        for (BrowserTab tab : TABS) {
            if (tab.browser == b) {
                return tab;
            }
        }
        return null;
    }

    /**
     * Which kinds of file a page's file input accepts, from its {@code accept} list
     * ("image/*", "video/mp4", ".mov"...): {photos, videos}. Both when it does not say, or
     * when it also takes other kinds of file (".pdf", "application/*", "*\/*"...): a general
     * "upload a file" input takes videos too, even if its list names only picture types.
     */
    static boolean[] acceptedKinds(@Nullable List<String> accept) {
        boolean photos = false;
        boolean videos = false;
        boolean other = false;
        if (accept != null) {
            for (String raw : accept) {
                for (String part : raw.toLowerCase(Locale.ROOT).split("[,;|\\s]+")) {
                    if (part.isEmpty()) {
                        continue;
                    }
                    if (part.startsWith("image/") || part.matches("\\.?(png|jpe?g|gif|webp|heic|heif|bmp)")) {
                        photos = true;
                    } else if (part.startsWith("video/") || part.matches("\\.?(mp4|mov|m4v|webm|mkv|avi|3gp)")) {
                        videos = true;
                    } else if (part.startsWith(".") || part.contains("/")) {
                        // A file type that is neither: documents, audio, "*\/*", anything.
                        other = true;
                    }
                    // Anything else is a description ("Image Types|.png;.jpg"), not a type.
                }
            }
        }
        return other || (!photos && !videos) ? new boolean[] {true, true} : new boolean[] {photos, videos};
    }
}
