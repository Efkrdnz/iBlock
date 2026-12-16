package io.github.efkrdnz.blockphone.client.spotify;

import io.github.efkrdnz.blockphone.client.spotify.SpotifyItems.Device;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import org.jetbrains.annotations.Nullable;

/** Where Spotify plays: the player's computer, phone, speakers... Tap one to move the music there. */
public class SpotifyDevicesScreen extends SpotifyBaseScreen {
    private final List<Device> devices = new ArrayList<>();
    private boolean loading;
    @Nullable
    private Text problem;
    private int untilRefresh;

    public SpotifyDevicesScreen(Screen parent) {
        super(Text.translatable("spotify.blockphone.devices"), parent);
        addTitleButton(SpotifyIcons.REPEAT, this::load);
        load();
    }

    private void load() {
        loading = true;
        untilRefresh = 100;
        SpotifyPlayer.devices(list -> {
            loading = false;
            problem = null;
            devices.clear();
            devices.addAll(list);
        }, e -> {
            loading = false;
            problem = SpotifyPlayer.problem(e);
        });
    }

    @Override
    public void tick() {
        if (--untilRefresh <= 0 && !loading) {
            load(); // A device may have just been opened.
        }
    }

    @Override
    protected int renderScrolled(DrawContext ctx, int left, int top, int width, int mouseX, int mouseY) {
        int y = top + 4;
        if (problem != null) {
            y += drawWrapped(ctx, problem, left + 6, y, width - 12, 0xFFFF8080) + 8;
        } else if (devices.isEmpty()) {
            if (loading) {
                centered(ctx, Text.translatable("spotify.blockphone.loading").getString(), y + 10, MUTED);
                return 30;
            }
        }
        for (Device device : devices) {
            if (visible(y, 22)) {
                boolean hover = hovered(left, y, width, 21, mouseX, mouseY);
                ctx.fill(left + 2, y, left + width - 2, y + 21, hover ? 0xFF2A2A36 : CARD);
                int color = device.active() ? GREEN : TEXT;
                SpotifyIcons.draw(ctx, SpotifyIcons.device(device.type()), left + 7, y + 7, color);
                line(ctx, device.name(), left + 19, y + 3, width - 26, color);
                String detail = device.active() ? Text.translatable("spotify.blockphone.this_device").getString()
                        : device.type();
                line(ctx, detail, left + 19, y + 12, width - 26, MUTED);
                if (!device.restricted()) {
                    hit(left, y, width, 21, () -> {
                        SpotifyPlayer.transfer(device);
                        openNowPlaying();
                    });
                }
            }
            y += 23;
        }
        y += 4;
        y += drawWrapped(ctx, Text.translatable("spotify.blockphone.devices_hint"), left + 6, y, width - 12, MUTED) + 6;
        return y - top;
    }
}
