package io.github.efkrdnz.blocksocial.server;

import io.github.efkrdnz.blocksocial.net.MessageVideo;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/** Container framing, private attachment lookup and backward-compatible NBT checks. */
public final class MessageAttachmentCheck {
    private MessageAttachmentCheck() {
    }

    public static void run() {
        byte[] sample = ByteBuffer.allocate(72)
                .putInt(16).putInt(0x66747970).putInt(0x69736f6d).putInt(0)
                .putInt(12).putInt(0x6d646174).putInt(42)
                .putInt(44).putInt(0x6d6f6f76).putInt(36).putInt(0x7472616b).putInt(28).putInt(0x6d646961)
                .putInt(20).putInt(0x68646c72).putLong(0).putInt(0x76696465).array();
        require(MessageVideo.valid(sample), "MP4 framing with a video handler");
        for (int length = 0; length < sample.length; length++) {
            require(!MessageVideo.valid(Arrays.copyOf(sample, length)), "Truncated MP4");
        }
        require(!MessageVideo.valid(Arrays.copyOf(sample, MessageVideo.MAX_BYTES + 1)), "Oversize video");
        byte[] large = Arrays.copyOf(sample, MessageVideo.MAX_BYTES);
        ByteBuffer.wrap(large).putInt(sample.length, large.length - sample.length).putInt(sample.length + 4, 0x66726565);
        require(MessageVideo.valid(large), "Video may exceed the image limit up to the exact clip limit");
        require(ImageStore.inspect(large) == null, "Video rejected as a poster");
        sample[71] = 0;
        require(!MessageVideo.valid(sample), "Missing video handler");
        ByteBuffer.wrap(sample).putInt(16, Integer.MAX_VALUE);
        require(!MessageVideo.valid(sample), "Overflowing box length");

        UUID from = UUID.randomUUID();
        UUID to = UUID.randomUUID();
        String id = "00112233445566778899aabbccddeeff";
        var post = new SocialData.Post();
        post.author = from;
        post.caption = "Test";
        post.details = "{}";
        post.imageId = "0011223344556677";
        require(SocialData.Post.read(post.write()).video == null, "Existing photo post remains a photo");
        post.video = id;
        post.videoBytes = large.length;
        var restored = SocialData.Post.read(post.write());
        require(id.equals(restored.video) && restored.videoBytes == large.length
                && post.imageId.equals(restored.imageId), "Post video and poster survive saving");
        var data = new SocialData();
        data.posts.add(restored);
        require(data.findPost(restored.id) == restored, "Live post resolves to its clip");
        data.posts.remove(restored);
        require(data.findPost(restored.id) == null, "Deleted post no longer resolves");
        var video = new SocialData.Message(1, from, to, 42, "[Video]", null, 0, "", null, 0, 0, id, 72);
        var text = new SocialData.Message(2, from, to, 44, "plain text");
        require(SocialData.Message.read(text.write()).equals(text), "Missing video fields on existing messages");
        require(SocialData.Message.read(video.write()).equals(video), "Attachment id and size survive saving");
        require(VideoStore.inConversation(List.of(video), id), "Video linked to requested conversation");
        require(!VideoStore.inConversation(List.of(text), id), "Video unavailable outside requested conversation");
        require(!VideoStore.inConversation(List.of(video), "../" + id), "Reject invalid file identifiers");
        var expired = SocialData.Message.read(video.withoutVideo().write());
        require(expired.isVideo() && !VideoStore.inConversation(List.of(expired), id), "Expired video loses download access");
    }

    private static void require(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}
