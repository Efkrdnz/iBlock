package io.github.efkrdnz.maidlink.client;

import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import io.github.efkrdnz.blocksocial.client.ui.SocialStyle;
import io.github.efkrdnz.blockphone.client.screen.AppScreen;
import io.github.efkrdnz.blockphone.client.screen.PhoneSounds;
import io.github.efkrdnz.blockphone.client.screen.PixelButton;
import io.github.efkrdnz.maidlink.ai.AiClient;
import io.github.efkrdnz.maidlink.ai.AiException;
import io.github.efkrdnz.maidlink.ai.AiProvider;
import io.github.efkrdnz.maidlink.ai.AiSettings;
import io.github.efkrdnz.maidlink.ai.SpeechClient;
import io.github.efkrdnz.blocksocial.client.voice.VoicePlayer;
import java.util.List;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Style;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import org.jetbrains.annotations.Nullable;

/**
 * Which AI the maids think with: Claude, Gemini, or GPT and other OpenAI-compatible servers,
 * with your own key. Saved on this computer only.
 */
public class MaidSettingsScreen extends AppScreen {
    private final AiSettings settings = AiSettings.get();
    private TextFieldWidget keyField;
    private TextFieldWidget modelField;
    @Nullable
    private TextFieldWidget baseField;
    private final PixelButton[] providers = new PixelButton[AiProvider.values().length];
    private PixelButton listButton;
    private PixelButton bubblesButton;
    private PixelButton testButton;
    private PixelButton inputButton;
    private PixelButton speechButton;
    private PixelButton voiceButton;
    @Nullable
    private Text result;
    private boolean resultGood;
    private boolean testing;
    private int bottomY;

    public MaidSettingsScreen(Screen parent) {
        super(Text.translatable("maidlink.settings.title"), parent, MaidLinkClient.ACCENT);
    }

    @Override
    protected boolean lightContent() {
        return true;
    }

    @Override
    protected void init() {
        super.init();
        AiProvider p = settings.provider;
        int left = frame.screenLeft() + 4;
        int w = frame.screenWidth() - 8;
        int y = appTop() + 4;
        int bw = (w - 4) / 3;
        for (int i = 0; i < providers.length; i++) {
            providers[i] = new PixelButton(left + i * (bw + 2), y, bw, 13);
        }
        y += 17;
        y += 10;
        keyField = SocialStyle.field(textRenderer, left, y, w, 12, Text.translatable("maidlink.settings.key"));
        keyField.setMaxLength(400);
        keyField.setText(settings.key(p));
        keyField.setPlaceholder(Text.translatable(p.keyOptional() ? "maidlink.settings.key.optional" : "maidlink.settings.key.hint")
                .formatted(Formatting.DARK_GRAY));
        // Keys are secret: show stars, and the last four characters so you can tell which.
        keyField.setRenderTextProvider((visible, first) -> OrderedText.styledForwardsVisitedString(mask(visible, first), Style.EMPTY));
        keyField.setChangedListener(text -> {
            settings.setKey(settings.provider, text);
            result = null;
        });
        addDrawableChild(keyField);
        y += 16;
        y += 10;
        modelField = SocialStyle.field(textRenderer, left, y, w - 34, 12, Text.translatable("maidlink.settings.model"));
        modelField.setMaxLength(200);
        modelField.setText(settings.model(p));
        modelField.setCursorToStart(false);
        modelField.setPlaceholder(Text.translatable("maidlink.settings.model.auto").formatted(Formatting.DARK_GRAY));
        modelField.setChangedListener(text -> {
            settings.setModel(settings.provider, text);
            result = null;
        });
        addDrawableChild(modelField);
        listButton = new PixelButton(left + w - 32, y, 32, 12);
        y += 16;
        baseField = null;
        if (p == AiProvider.OPENAI) {
            y += 10;
            baseField = SocialStyle.field(textRenderer, left, y, w, 12, Text.translatable("maidlink.settings.base"));
            baseField.setMaxLength(300);
            baseField.setText(settings.base(p));
            baseField.setChangedListener(text -> {
                settings.setBase(AiProvider.OPENAI, text);
                result = null;
            });
            addDrawableChild(baseField);
            y += 16;
        }
        bubblesButton = new PixelButton(left, y, w, 13);
        y += 16;
        speechButton = new PixelButton(left, y, w, 13);
        y += 16;
        voiceButton = new PixelButton(left, y, w, 13);
        y += 16;
        inputButton = new PixelButton(left, y, w - 48, 13);
        testButton = new PixelButton(left + w - 46, y, 46, 13);
        y += 17;
        bottomY = y;
    }

    private String mask(String visible, int first) {
        String all = keyField.getText();
        StringBuilder out = new StringBuilder(visible.length());
        for (int i = 0; i < visible.length(); i++) {
            int at = first + i;
            out.append(at >= all.length() - 4 ? visible.charAt(i) : '*');
        }
        return out.toString();
    }

    @Override
    protected void renderApp(DrawContext ctx, int mouseX, int mouseY, float delta) {
        AiProvider p = settings.provider;
        int left = frame.screenLeft() + 4;
        int w = frame.screenWidth() - 8;
        boolean modern = frame.modern();
        int neutral = modern ? ModernUi.colors().tint() : 0xFF3A3A48;
        int primary = modern ? ModernUi.ACTION : MaidLinkClient.ACCENT;
        for (int i = 0; i < providers.length; i++) {
            AiProvider option = AiProvider.values()[i];
            boolean on = option == p;
            providers[i].draw(ctx, textRenderer, Text.translatable("maidlink.provider." + option.key()),
                    on ? primary : neutral, mouseX, mouseY);
        }
        label(ctx, Text.translatable(p.keyOptional() ? "maidlink.settings.key.optional_label" : "maidlink.settings.key"),
                left, keyField.getY() - 9);
        label(ctx, Text.translatable("maidlink.settings.model"), left, modelField.getY() - 9);
        listButton.draw(ctx, textRenderer, Text.translatable("maidlink.settings.list"), modern ? ModernUi.colors().tint() : 0xFF4A4A60, mouseX, mouseY);
        if (baseField != null) {
            label(ctx, Text.translatable("maidlink.settings.base"), left, baseField.getY() - 9);
        }
        bubblesButton.draw(ctx, textRenderer, Text.translatable(settings.bubbles ? "maidlink.settings.bubbles.on"
                : "maidlink.settings.bubbles.off"), modern && settings.bubbles ? primary : neutral, mouseX, mouseY);
        AiProvider speech = settings.speechProvider();
        Text speechLabel = switch (settings.speech) {
            case "off" -> Text.translatable("maidlink.settings.voice.off");
            case "gemini", "openai" -> Text.translatable("maidlink.provider." + settings.speech);
            default -> speech == null ? Text.translatable("maidlink.settings.voice.auto")
                    : Text.translatable("maidlink.settings.voice.auto_is", Text.translatable("maidlink.provider." + speech.key()));
        };
        boolean speechOk = speech != null;
        speechButton.draw(ctx, textRenderer, Text.translatable("maidlink.settings.voice", speechLabel),
                speechOk ? neutral : modern ? ModernUi.colors().card() : 0xFF4A2A30, mouseX, mouseY);
        voiceButton.draw(ctx, textRenderer, settings.voice.isEmpty() ? Text.translatable("maidlink.settings.her_voice.own")
                : Text.translatable("maidlink.settings.her_voice", settings.voice), speechOk ? neutral : modern ? ModernUi.colors().card() : 0xFF2A2A34, mouseX, mouseY);
        inputButton.draw(ctx, textRenderer, Text.translatable("maidlink.input.title"), neutral, mouseX, mouseY);
        testButton.draw(ctx, textRenderer, Text.translatable(testing ? "maidlink.settings.testing" : "maidlink.settings.test"),
                primary, mouseX, mouseY);
        int y = bottomY;
        Text below = result != null ? result : Text.translatable("maidlink.settings.where." + p.key());
        int color = modern ? (result == null ? ModernUi.colors().muted() : resultGood ? SocialStyle.successInk() : SocialStyle.errorInk())
                : (result == null ? 0xFF9090A0 : resultGood ? 0xFF7CE08A : 0xFFFF8A8A);
        for (OrderedText line : textRenderer.wrapLines(below, w)) {
            ctx.drawText(textRenderer, line, left, y, color, false);
            y += 9;
        }
        y += 3;
        for (OrderedText line : textRenderer.wrapLines(Text.translatable("maidlink.settings.privacy"), w)) {
            if (y + 9 > frame.screenBottom()) {
                break;
            }
            ctx.drawText(textRenderer, line, left, y, modern ? ModernUi.colors().muted() : 0xFF6A6A7A, false);
            y += 9;
        }
    }

    private void label(DrawContext ctx, Text text, int x, int y) {
        ctx.drawText(textRenderer, text, x, y - (frame.modern() ? 2 : 0), frame.modern() ? ModernUi.colors().ink() : 0xFFB0B0C0, false);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            for (int i = 0; i < providers.length; i++) {
                if (providers[i].contains(mouseX, mouseY)) {
                    PhoneSounds.click();
                    settings.provider = AiProvider.values()[i];
                    result = null;
                    settings.save();
                    clearAndInit();
                    return true;
                }
            }
            if (listButton.contains(mouseX, mouseY)) {
                PhoneSounds.click();
                settings.save();
                client.setScreen(new MaidModelsScreen(this));
                return true;
            }
            if (bubblesButton.contains(mouseX, mouseY)) {
                PhoneSounds.click();
                settings.bubbles = !settings.bubbles;
                settings.save();
                return true;
            }
            if (speechButton.contains(mouseX, mouseY)) {
                PhoneSounds.click();
                java.util.List<String> modes = java.util.List.of("auto", "gemini", "openai", "off");
                settings.speech = modes.get((Math.max(0, modes.indexOf(settings.speech)) + 1) % modes.size());
                settings.voice = "";
                result = speechHint();
                resultGood = settings.speechProvider() != null;
                settings.save();
                return true;
            }
            if (voiceButton.contains(mouseX, mouseY)) {
                AiProvider speech = settings.speechProvider();
                if (speech != null) {
                    PhoneSounds.click();
                    java.util.List<String> voices = speech == AiProvider.GEMINI ? SpeechClient.GEMINI_VOICES : SpeechClient.OPENAI_VOICES;
                    // Each her own, then each voice in turn.
                    int at = voices.indexOf(settings.voice);
                    settings.voice = at + 1 >= voices.size() ? "" : voices.get(at + 1);
                    settings.save();
                    result = settings.voice.isEmpty() ? Text.translatable("maidlink.settings.her_voice.own_hint") : null;
                    resultGood = true;
                    if (!settings.voice.isEmpty()) {
                        preview(speech);
                    }
                }
                return true;
            }
            if (inputButton.contains(mouseX, mouseY)) {
                PhoneSounds.click();
                client.setScreen(new MaidInputScreen(this));
                return true;
            }
            if (testButton.contains(mouseX, mouseY) && !testing) {
                PhoneSounds.click();
                test();
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    /** What the voice setting does now: who hears you, or why nobody can. */
    private Text speechHint() {
        AiProvider speech = settings.speechProvider();
        if (settings.speech.equals("off")) {
            return Text.translatable("maidlink.settings.voice.hint_off");
        }
        if (speech == null) {
            return Text.translatable("maidlink.settings.voice.hint_none");
        }
        return Text.translatable("maidlink.settings.voice.hint", Text.translatable("maidlink.provider." + speech.key()));
    }

    /** Says a line in the chosen voice, so you can hear it. */
    private void preview(AiProvider speech) {
        SpeechClient client = SpeechClient.of(settings);
        if (client == null) {
            return;
        }
        String voice = settings.voice;
        result = Text.translatable("maidlink.settings.her_voice.loading", voice);
        resultGood = true;
        client.speak(Text.translatable("maidlink.settings.her_voice.sample").getString(), voice)
                .whenComplete((pcm, error) -> this.client.execute(() -> {
                    if (!voice.equals(settings.voice)) {
                        return;
                    }
                    if (error != null) {
                        AiException e = AiException.of(error);
                        result = Text.translatable("maidlink.voice.voice_failed", Text.translatable("maidlink.error.ai." + e.code));
                        resultGood = false;
                        return;
                    }
                    result = Text.translatable("maidlink.settings.her_voice.playing", voice);
                    VoicePlayer.play("maidlink:preview", pcm);
                }));
    }

    /** Asks the model for one line, to show that the key and model work. */
    private void test() {
        settings.save();
        testing = true;
        result = null;
        AiProvider p = settings.provider;
        AiClient start = AiClient.of(settings);
        var ready = start.model().isEmpty()
                ? start.models().thenApply(models -> {
                    String picked = AiClient.pick(p, models);
                    if (picked.isEmpty()) {
                        throw new AiException("no_model", "");
                    }
                    client.execute(() -> {
                        settings.setModel(p, picked);
                        settings.save();
                        modelField.setText(picked);
                    });
                    return new AiClient(p, settings.key(p), picked, settings.base(p));
                })
                : java.util.concurrent.CompletableFuture.completedFuture(start);
        ready.thenCompose(ai -> ai.chat("You are a cheerful maid. Answer in one short sentence.",
                        List.of(new AiClient.Turn(true, "Can you hear me? This is a phone test."))))
                .whenComplete((reply, error) -> client.execute(() -> {
                    testing = false;
                    if (error != null) {
                        AiException e = AiException.of(error);
                        resultGood = false;
                        result = Text.translatable("maidlink.error.ai." + e.code);
                    } else {
                        resultGood = true;
                        result = Text.translatable("maidlink.settings.works", reply);
                    }
                }));
    }

    @Override
    public void removed() {
        settings.save();
    }

    /** Sets the model, from the model list. */
    void chooseModel(String model) {
        settings.setModel(settings.provider, model);
        settings.save();
        result = null;
    }
}
