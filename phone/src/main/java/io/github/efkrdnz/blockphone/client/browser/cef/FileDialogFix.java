package io.github.efkrdnz.blockphone.client.browser.cef;

import io.github.efkrdnz.blockphone.BlockPhone;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Stream;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.system.Library;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.SharedLibrary;
import org.lwjgl.system.jni.JNINativeInterface;
import org.lwjgl.system.jni.JNINativeMethod;

/**
 * Makes "choose a file" work in MCEF's Chromium.
 *
 * <p>The native library MCEF downloads (java-cef build a78e832) exports the function
 * behind {@code CefFileDialogCallback.Continue} under its C++ name instead of the name
 * Java looks for, so every call fails and the page is told the dialog was cancelled.
 * This finds that function in the library and registers it for the Java method by
 * hand. With a library that exports it properly, nothing is changed.
 */
final class FileDialogFix {
    private static final String CLASS = "org.cef.callback.CefFileDialogCallback_N";
    private static final String JNI_NAME = "Java_org_cef_callback_CefFileDialogCallback_1N_N_1Continue";
    /** The same function's C++ names: Itanium (Linux, macOS) and Microsoft (Windows). */
    private static final List<String> MANGLED = List.of(
            "_Z58Java_org_cef_callback_CefFileDialogCallback_1N_N_1ContinueP7JNIEnv_P8_jobjectlS2_",
            "?Java_org_cef_callback_CefFileDialogCallback_1N_N_1Continue@@YAXPEAUJNIEnv_@@PEAV_jobject@@_J1@Z");

    @Nullable
    private static Boolean works;

    private FileDialogFix() {
    }

    /** True if files chosen for a page can be handed to it. Render thread. */
    static boolean ensure() {
        if (works == null) {
            works = apply();
        }
        return works;
    }

    private static boolean apply() {
        Optional<Path> path = findLibrary();
        if (path.isEmpty()) {
            BlockPhone.LOGGER.warn("Could not find MCEF's jcef library to set up file uploads");
            return false;
        }
        try {
            SharedLibrary library = Library.loadNative(FileDialogFix.class, "org.lwjgl", path.get().toString());
            if (library.getFunctionAddress(JNI_NAME) != 0) {
                return true; // Exported properly: Java finds it by itself.
            }
            long function = 0;
            for (String name : MANGLED) {
                function = library.getFunctionAddress(name);
                if (function != 0) {
                    break;
                }
            }
            if (function == 0) {
                BlockPhone.LOGGER.warn("MCEF's jcef library has no file dialog function; uploads will not work");
                return false;
            }
            Class<?> callback = Class.forName(CLASS, true, FileDialogFix.class.getClassLoader());
            try (MemoryStack stack = MemoryStack.stackPush()) {
                JNINativeMethod.Buffer methods = JNINativeMethod.calloc(1, stack);
                methods.get(0)
                        .name(stack.UTF8("N_Continue"))
                        .signature(stack.UTF8("(JLjava/util/Vector;)V"))
                        .fnPtr(function);
                int result = JNINativeInterface.RegisterNatives(callback, methods);
                if (result != 0) {
                    BlockPhone.LOGGER.warn("Could not register the file dialog function ({})", result);
                    return false;
                }
            }
            BlockPhone.LOGGER.info("Set up file uploads for the browser");
            return true;
        } catch (Throwable e) {
            BlockPhone.LOGGER.warn("Could not set up file uploads for the browser", e);
            return false;
        }
    }

    /** MCEF says where its libraries are in the {@code jcef.path} property. */
    private static Optional<Path> findLibrary() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        String file = os.contains("win") ? "jcef.dll" : os.contains("mac") ? "libjcef.dylib" : "libjcef.so";
        String root = System.getProperty("jcef.path");
        if (root == null || root.isBlank()) {
            return Optional.empty();
        }
        Path dir = Path.of(root);
        if (Files.isRegularFile(dir.resolve(file))) {
            return Optional.of(dir.resolve(file));
        }
        try (Stream<Path> walk = Files.walk(dir, 5)) {
            return walk.filter(p -> p.getFileName().toString().equals(file)).findFirst();
        } catch (IOException e) {
            return Optional.empty();
        }
    }
}
