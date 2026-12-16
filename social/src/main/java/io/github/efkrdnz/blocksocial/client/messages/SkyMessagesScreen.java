package io.github.efkrdnz.blocksocial.client.messages;

import net.minecraft.client.gui.screen.Screen;

/** Same conversations, callbacks and badges as the original app, with a dedicated Sky inbox. */
public final class SkyMessagesScreen extends MessagesScreen {
    public SkyMessagesScreen(Screen home) {
        super(home);
    }

    @Override
    protected boolean modernInbox() {
        return true;
    }
}
