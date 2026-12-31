package ir.aturzone.openhub.files;

import android.graphics.Bitmap;
import android.graphics.ColorSpace;
import android.graphics.ImageDecoder;
import ir.aturzone.openhub.bridge.Failures;
import ir.aturzone.openhub.bridge.Message;
import ir.aturzone.openhub.bridge.Ops;
import ir.aturzone.openhub.bridge.Requests;
import ir.aturzone.openhub.bridge.Router;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Makes pixels of one PNG, JPEG, WebP or GIF (its first picture) with the decoder of the phone. The picture is scaled to the limits of Blood while it
 * is read and turned as its camera says. Nothing of it is stored or logged.
 */
public final class Images implements Router.Worker {
    /** One picture at a time: two large ones together could be too much for the phone. */
    private final ThreadPoolExecutor thread = new ThreadPoolExecutor(1, 1, 5, TimeUnit.SECONDS, new LinkedBlockingQueue<>(),
            work -> {
                Thread made = new Thread(work, "images");
                made.setPriority(Thread.MIN_PRIORITY + 1);
                return made;
            });

    public Images() {
        thread.allowCoreThreadTimeOut(true);
    }

    @Override public boolean start(Message message, Requests.Request request) {
        if (message.op != Ops.FILE_DECODE) return false;
        ImageCodec.Ask ask;
        try {
            ask = ImageCodec.ask(message.payload);
        } catch (IllegalArgumentException e) {
            request.fail(Failures.BAD_REQUEST);
            return true;
        }
        Parts.collect(request, ask.size, bytes -> thread.execute(() -> decode(bytes, ask, request)));
        return true;
    }

    private static void decode(byte[] bytes, ImageCodec.Ask ask, Requests.Request request) {
        if (request.cancelled()) return;
        if (!ImageCodec.known(bytes)) {
            request.fail(Failures.UNSUPPORTED);
            return;
        }
        Bitmap bitmap = null;
        try {
            bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes)), (decoder, info, source) -> {
                int[] size = ImageCodec.fit(info.getSize().getWidth(), info.getSize().getHeight(), ask.side, ask.pixels);
                if (size == null) throw new TooLarge();
                // The pixels are read back, so they may not be in the memory of the graphics chip.
                decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB));
                decoder.setTargetSize(size[0], size[1]);
            });
            int width = bitmap.getWidth();
            int height = bitmap.getHeight();
            int[] pixels = new int[width * height];
            bitmap.getPixels(pixels, 0, width, 0, 0, width, height);
            request.done(ImageCodec.decoded(width, height, pixels));
        } catch (TooLarge | OutOfMemoryError e) {
            request.fail(Failures.TOO_LARGE);
        } catch (IOException | RuntimeException e) {
            // A damaged picture. What the decoder says about it is not kept.
            request.fail(Failures.CORRUPT);
        } finally {
            if (bitmap != null) bitmap.recycle();
        }
    }

    private static final class TooLarge extends RuntimeException {
        private static final long serialVersionUID = 1L;
    }
}
