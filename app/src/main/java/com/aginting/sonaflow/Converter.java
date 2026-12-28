package com.aginting.sonaflow;

import android.content.*;
import android.media.*;
import android.net.Uri;
import android.os.Environment;
import android.provider.MediaStore;
import com.naman14.androidlame.*;
import java.io.*;
import java.nio.*;

class Converter {
    /** bitrate 0 berarti WAV 16-bit. */
    static void convert(Context c, Uri input, String name, int bitrate) throws Exception {
        boolean wav = bitrate == 0;
        File tmp = File.createTempFile("sona", ".tmp", c.getCacheDir());
        MediaExtractor ex = new MediaExtractor();
        MediaCodec codec = null;
        AndroidLame lame = null;
        try {
            ex.setDataSource(c, input, null);
            MediaFormat format = null;
            for (int i = 0; i < ex.getTrackCount(); i++) {
                MediaFormat f = ex.getTrackFormat(i);
                if (f.getString(MediaFormat.KEY_MIME).startsWith("audio/")) {
                    ex.selectTrack(i);
                    format = f;
                    break;
                }
            }
            if (format == null) throw new IOException("Video ini tidak punya audio");
            codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME));
            codec.configure(format, null, null, 0);
            codec.start();
            int rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE);
            int channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
            boolean isFloat = false;
            try (RandomAccessFile out = new RandomAccessFile(tmp, "rw")) {
                if (wav) out.write(new byte[44]);
                MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
                boolean inputDone = false;
                while (true) {
                    if (!inputDone) {
                        int in = codec.dequeueInputBuffer(10000);
                        if (in >= 0) {
                            int size = ex.readSampleData(codec.getInputBuffer(in), 0);
                            if (size < 0) {
                                codec.queueInputBuffer(in, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                                inputDone = true;
                            } else {
                                codec.queueInputBuffer(in, 0, size, ex.getSampleTime(), 0);
                                ex.advance();
                            }
                        }
                    }
                    int o = codec.dequeueOutputBuffer(info, 10000);
                    if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        MediaFormat f = codec.getOutputFormat();
                        rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                        channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                        isFloat = f.containsKey(MediaFormat.KEY_PCM_ENCODING)
                            && f.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT;
                    }
                    if (o < 0) continue;
                    ByteBuffer b = codec.getOutputBuffer(o);
                    b.position(info.offset).limit(info.offset + info.size);
                    b.order(ByteOrder.nativeOrder());
                    int frames = info.size / (isFloat ? 4 : 2) / channels;
                    short[] left = new short[frames], right = new short[frames];
                    for (int i = 0; i < frames; i++) {
                        for (int ch = 0; ch < channels; ch++) {
                            short s = isFloat
                                ? (short) (Math.max(-1f, Math.min(1f, b.getFloat())) * 32767)
                                : b.getShort();
                            if (ch == 0) left[i] = right[i] = s;
                            else if (ch == 1) right[i] = s;
                        }
                    }
                    codec.releaseOutputBuffer(o, false);
                    if (frames > 0 && wav) {
                        ByteBuffer w = ByteBuffer.allocate(frames * 4).order(ByteOrder.LITTLE_ENDIAN);
                        for (int i = 0; i < frames; i++) w.putShort(left[i]).putShort(right[i]);
                        out.write(w.array());
                    } else if (frames > 0) {
                        if (lame == null) lame = new LameBuilder().setInSampleRate(rate)
                            .setOutSampleRate(rate > 48000 ? 48000 : rate)
                            .setOutChannels(2).setOutBitrate(bitrate).setQuality(2).build();
                        byte[] mp3 = new byte[frames * 2 + 7200];
                        int n = lame.encode(left, right, frames, mp3);
                        if (n < 0) throw new IOException("Encoder MP3 gagal");
                        out.write(mp3, 0, n);
                    }
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break;
                }
                if (wav) {
                    long data = out.length() - 44;
                    if (data > 0xFFFFFFFFL - 36) throw new IOException("Audio terlalu panjang untuk WAV");
                    ByteBuffer h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
                    h.put("RIFF".getBytes()).putInt((int) (data + 36)).put("WAVEfmt ".getBytes())
                     .putInt(16).putShort((short) 1).putShort((short) 2).putInt(rate)
                     .putInt(rate * 4).putShort((short) 4).putShort((short) 16)
                     .put("data".getBytes()).putInt((int) data);
                    out.seek(0);
                    out.write(h.array());
                } else if (lame != null) {
                    byte[] end = new byte[7200];
                    int n = lame.flush(end);
                    if (n > 0) out.write(end, 0, n);
                }
            }
            save(c, tmp, name + (wav ? ".wav" : ".mp3"), wav ? "audio/x-wav" : "audio/mpeg");
        } finally {
            if (lame != null) lame.close();
            if (codec != null) codec.release();
            ex.release();
            tmp.delete();
        }
    }

    private static void save(Context c, File f, String name, String mime) throws IOException {
        ContentResolver r = c.getContentResolver();
        ContentValues v = new ContentValues();
        v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
        v.put(MediaStore.MediaColumns.MIME_TYPE, mime);
        v.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_MUSIC + "/sonaFLOW");
        Uri uri = r.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, v);
        if (uri == null) throw new IOException("Tidak bisa menyimpan file");
        try (FileInputStream in = new FileInputStream(f);
             OutputStream out = r.openOutputStream(uri)) {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        } catch (IOException e) {
            r.delete(uri, null, null);
            throw e;
        }
    }
}
