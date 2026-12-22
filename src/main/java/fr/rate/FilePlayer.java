package fr.rate;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.Clip;
import javax.sound.sampled.FloatControl;
import javax.sound.sampled.LineEvent;
import java.io.ByteArrayInputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Joue les sons importés (config/rate/sounds) hors du moteur de Minecraft :
 * .wav lus directement, .ogg décodés avec stb_vorbis (fourni par LWJGL, déjà dans le jeu).
 */
final class FilePlayer {
    private record Pcm(byte[] data, float rate, int channels) {}

    private static final Map<Path, Pcm> CACHE = new ConcurrentHashMap<>();
    private static final ExecutorService POOL = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "Rate-sons");
        t.setDaemon(true);
        return t;
    });

    private FilePlayer() {}

    static void play(Path file, float volume, float pitch) {
        POOL.execute(() -> {
            try {
                Pcm pcm = CACHE.computeIfAbsent(file, FilePlayer::decode);
                AudioFormat fmt = new AudioFormat(pcm.rate() * Math.max(0.5f, Math.min(2f, pitch)), 16, pcm.channels(), true, false);
                Clip clip = AudioSystem.getClip();
                clip.open(fmt, pcm.data(), 0, pcm.data().length);
                if (clip.isControlSupported(FloatControl.Type.MASTER_GAIN)) {
                    FloatControl gain = (FloatControl) clip.getControl(FloatControl.Type.MASTER_GAIN);
                    float db = volume <= 0.001f ? gain.getMinimum() : (float) (20 * Math.log10(volume));
                    gain.setValue(Math.max(gain.getMinimum(), Math.min(gain.getMaximum(), db)));
                }
                clip.addLineListener(e -> {
                    if (e.getType() == LineEvent.Type.STOP) clip.close();
                });
                clip.start();
            } catch (Throwable t) {
                CACHE.remove(file);
                Sounds.lastError = file.getFileName() + " : " + t;
            }
        });
    }

    /** Oublie les fichiers décodés (après « Recharger »). */
    static void clearCache() {
        CACHE.clear();
    }

    private static Pcm decode(Path file) {
        try {
            byte[] bytes = Files.readAllBytes(file);
            String n = file.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
            return n.endsWith(".ogg") ? ogg(bytes) : wav(bytes);
        } catch (Exception e) {
            throw new IllegalStateException(e.getMessage(), e);
        }
    }

    /** .wav (ou tout format lisible par Java) converti en PCM 16 bits. */
    private static Pcm wav(byte[] bytes) throws Exception {
        try (AudioInputStream in = AudioSystem.getAudioInputStream(new ByteArrayInputStream(bytes))) {
            AudioFormat src = in.getFormat();
            AudioFormat dst = new AudioFormat(src.getSampleRate(), 16, src.getChannels(), true, false);
            try (AudioInputStream pcm = AudioSystem.getAudioInputStream(dst, in)) {
                return new Pcm(pcm.readAllBytes(), dst.getSampleRate(), dst.getChannels());
            }
        }
    }

    /** .ogg décodé par org.lwjgl.stb.STBVorbis (appelé par réflexion). */
    private static Pcm ogg(byte[] bytes) throws Exception {
        Class<?> stb = Class.forName("org.lwjgl.stb.STBVorbis");
        ByteBuffer data = ByteBuffer.allocateDirect(bytes.length).order(ByteOrder.nativeOrder());
        data.put(bytes).flip();
        IntBuffer channels = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder()).asIntBuffer();
        IntBuffer rate = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder()).asIntBuffer();
        ShortBuffer pcm = (ShortBuffer) stb.getMethod("stb_vorbis_decode_memory", ByteBuffer.class, IntBuffer.class, IntBuffer.class)
                .invoke(null, data, channels, rate);
        if (pcm == null) throw new IllegalStateException("fichier .ogg illisible");
        int n = pcm.remaining();
        byte[] out = new byte[n * 2];
        for (int i = 0; i < n; i++) {
            short v = pcm.get(i);
            out[i * 2] = (byte) v;
            out[i * 2 + 1] = (byte) (v >> 8);
        }
        try { // mémoire allouée par stb_vorbis
            Class.forName("org.lwjgl.system.MemoryUtil").getMethod("memFree", java.nio.Buffer.class).invoke(null, pcm);
        } catch (Throwable ignored) {
            // petite fuite plutôt qu'un crash
        }
        return new Pcm(out, rate.get(0), channels.get(0));
    }
}
