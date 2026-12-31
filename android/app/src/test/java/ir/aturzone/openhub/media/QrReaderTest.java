package ir.aturzone.openhub.media;

import static ir.aturzone.openhub.HostTests.check;
import static ir.aturzone.openhub.HostTests.equal;
import static ir.aturzone.openhub.HostTests.test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/** Codes of other encoders (fixtures/qr/codes.txt), first as modules and then as pictures that a camera could take. */
public final class QrReaderTest {
    private static final int WIDTH = 640;
    private static final int HEIGHT = 480;

    private QrReaderTest() {}

    private static final class Code {
        String name;
        int version;
        String level;
        int size;
        String text;
        boolean[] dark;
    }

    /** How a picture is taken. Tilt is the part by which one side is nearer. */
    private static final class View {
        double unit = 6;
        double turn;
        double tiltX;
        double tiltY;
        double blur;
        double noise;
        double shade;
        boolean light;
        boolean mirrored;
    }

    public static void run(Path file) throws Exception {
        List<Code> codes = new ArrayList<>();
        for (String line : Files.readAllLines(file)) {
            if (line.isEmpty() || line.startsWith("#")) continue;
            String[] words = line.split(" ");
            Code code = new Code();
            code.name = words[1];
            code.version = Integer.parseInt(words[2]);
            code.level = words[3];
            code.size = 17 + 4 * code.version;
            code.text = new String(Base64.getDecoder().decode(words[5]), StandardCharsets.UTF_8);
            byte[] bits = Base64.getDecoder().decode(words[6]);
            code.dark = new boolean[code.size * code.size];
            for (int i = 0; i < code.dark.length; i++) code.dark[i] = (bits[i / 8] >> (7 - i % 8) & 1) == 1;
            codes.add(code);
        }

        test("the fixture has every version and every level", () -> {
            Set<Integer> versions = new HashSet<>();
            Set<String> levels = new HashSet<>();
            for (Code code : codes) {
                versions.add(code.version);
                levels.add(code.level);
            }
            equal(40, versions.size());
            equal(4, levels.size());
        });
        test("every code reads from its modules, also mirrored", () -> {
            for (Code code : codes) {
                equal(code.name + code.text, code.name + new QrMatrix(code.size, code.dark).read());
                boolean[] flipped = new boolean[code.dark.length];
                for (int i = 0; i < flipped.length; i++) flipped[i] = code.dark[i % code.size * code.size + i / code.size];
                equal(code.name + code.text, code.name + new QrMatrix(code.size, flipped).read());
            }
        });
        test("a code reads with damage, and a ruined one reads as nothing rather than as something else", () -> {
            Random random = new Random(7);
            for (Code code : codes) {
                // What each level can repair, with room for bad luck. The square corners stay, as the camera needs them anyway.
                double share = code.level.equals("H") ? 0.015 : code.level.equals("Q") ? 0.01 : code.level.equals("M") ? 0.005 : 0.0015;
                if (code.version > 6) {
                    boolean[] hurt = spoiled(code, share, random);
                    equal(code.name + code.text, code.name + new QrMatrix(code.size, hurt).read());
                }
                for (int i = 0; i < 20; i++) {
                    String found = new QrMatrix(code.size, spoiled(code, 0.3, random)).read();
                    check(found == null || found.equals(code.text));
                }
            }
        });
        look(codes, "straight", new View());
        View turned = new View();
        turned.turn = 0.35;
        turned.blur = 0.6;
        turned.noise = 4;
        turned.shade = 0.3;
        look(codes, "turned, in uneven light", turned);
        View upside = new View();
        upside.turn = 2.9;
        upside.blur = 0.8;
        upside.noise = 5;
        look(codes, "almost upside down", upside);
        View tilted = new View();
        tilted.turn = 0.1;
        tilted.tiltX = 0.3;
        tilted.tiltY = 0.12;
        tilted.blur = 0.5;
        tilted.noise = 3;
        look(codes, "from the side", tilted);
        View inverted = new View();
        inverted.light = true;
        inverted.turn = 0.1;
        inverted.blur = 0.5;
        look(codes, "light on dark", inverted);
        View mirrored = new View();
        mirrored.mirrored = true;
        mirrored.turn = 0.2;
        look(codes, "mirrored", mirrored);
        View small = new View();
        small.unit = 3.2;
        small.blur = 0.5;
        small.noise = 3;
        look(codes, "small", small);
        View blurred = new View();
        blurred.unit = 7;
        blurred.blur = 2.2;
        blurred.noise = 6;
        look(codes, "out of focus", blurred);

        test("pictures without a code give nothing", () -> {
            QrReader reader = new QrReader();
            Random random = new Random(3);
            byte[] noise = new byte[WIDTH * HEIGHT];
            byte[] even = new byte[WIDTH * HEIGHT];
            byte[] board = new byte[WIDTH * HEIGHT];
            byte[] rings = new byte[WIDTH * HEIGHT];
            Arrays.fill(even, (byte) 200);
            for (int i = 0; i < board.length; i++) {
                int x = i % WIDTH;
                int y = i / WIDTH;
                board[i] = (byte) ((x / 7 + y / 9) % 2 == 0 ? 40 : 200);
                int ring = Math.max(Math.abs(x % 80 / 7 - 5), Math.abs(y % 80 / 7 - 5));
                // Many large squares, as if a hundred codes had their corners here.
                rings[i] = (byte) (ring <= 1 || ring == 3 ? 20 : 220);
            }
            for (byte[] each : new byte[][] {even, board, rings}) equal(true, reader.read(each, WIDTH, HEIGHT) == null);
            for (int i = 0; i < 12; i++) {
                random.nextBytes(noise);
                equal(true, reader.read(noise, WIDTH, HEIGHT) == null);
            }
        });
        test("a code that is half outside, or a picture that is too small, gives nothing", () -> {
            QrReader reader = new QrReader();
            byte[] whole = picture(codes.get(0), new View(), new Random(1));
            byte[] half = new byte[whole.length];
            Arrays.fill(half, (byte) 128);
            for (int y = 0; y < HEIGHT; y++) System.arraycopy(whole, y * WIDTH + WIDTH / 2, half, y * WIDTH, WIDTH / 2);
            equal(true, reader.read(half, WIDTH, HEIGHT) == null);
            equal(true, reader.read(new byte[400], 20, 20) == null);
            // Fewer pixels than it says.
            equal(true, reader.read(new byte[100], WIDTH, HEIGHT) == null);
        });
        test("one reader reads one picture after another, of any size", () -> {
            QrReader reader = new QrReader();
            Code code = codes.get(0);
            byte[] picture = picture(code, new View(), new Random(1));
            equal(code.text, reader.read(picture, WIDTH, HEIGHT));
            equal(true, reader.read(new byte[300 * 260], 300, 260) == null);
            equal(code.text, reader.read(picture, WIDTH, HEIGHT));
            reader.forget();
            equal(code.text, reader.read(picture, WIDTH, HEIGHT));
        });
    }

    /** All codes that fit the picture at that size, up to version 25: what is denser is no pairing code. */
    private static void look(List<Code> codes, String name, View view) {
        test("a picture of a code, " + name, () -> {
            int[] seen = new int[1];
            List<Code> fitting = new ArrayList<>();
            for (Code code : codes) {
                if (code.version <= 25 && code.size * view.unit * (Math.abs(Math.sin(view.turn)) + Math.abs(Math.cos(view.turn))) * (1 + view.tiltX) < HEIGHT - 20) fitting.add(code);
            }
            check(fitting.size() >= 5);
            StringBuffer wrong = new StringBuffer();
            fitting.parallelStream().forEach(code -> {
                String found = new QrReader().read(picture(code, view, new Random(code.version)), WIDTH, HEIGHT);
                if (!code.text.equals(found)) wrong.append(' ').append(code.name).append(found == null ? "" : " as something else");
            });
            equal("", wrong.toString());
        });
    }

    private static boolean[] spoiled(Code code, double share, Random random) {
        boolean[] out = code.dark.clone();
        for (int i = 0; i < out.length; i++) if (random.nextDouble() < share) out[i] = !out[i];
        return out;
    }

    private static byte[] picture(Code code, View view, Random random) {
        float[] out = new float[WIDTH * HEIGHT];
        double cos = Math.cos(view.turn) / view.unit;
        double sin = Math.sin(view.turn) / view.unit;
        double reach = code.size * view.unit;
        for (int y = 0; y < HEIGHT; y++) {
            for (int x = 0; x < WIDTH; x++) {
                float sum = 0;
                for (int part = 0; part < 4; part++) {
                    double px = x + 0.25 + part % 2 * 0.5 - WIDTH / 2.0;
                    double py = y + 0.25 + part / 2 * 0.5 - HEIGHT / 2.0;
                    double near = 1 - (view.tiltX * px + view.tiltY * py) / reach;
                    double column = (cos * px + sin * py) / near + code.size / 2.0;
                    double row = (cos * py - sin * px) / near + code.size / 2.0;
                    if (view.mirrored) column = code.size - column;
                    boolean inside = column >= 0 && row >= 0 && column < code.size && row < code.size;
                    boolean dark = inside && code.dark[(int) row * code.size + (int) column];
                    boolean paper = column >= -4 && row >= -4 && column < code.size + 4 && row < code.size + 4;
                    sum += paper ? (dark != view.light ? 25 : 225) : 110;
                }
                out[y * WIDTH + x] = sum / 4;
            }
        }
        if (view.blur > 0) out = blurred(blurred(out, view.blur, 1), view.blur, WIDTH);
        byte[] grey = new byte[out.length];
        for (int i = 0; i < grey.length; i++) {
            double value = out[i] * (1 - view.shade * (i % WIDTH) / WIDTH) + random.nextGaussian() * view.noise;
            grey[i] = (byte) Math.max(0, Math.min(255, (int) value));
        }
        return grey;
    }

    /** Along the rows with {@code step} 1, along the columns with the width. */
    private static float[] blurred(float[] in, double blur, int step) {
        int reach = (int) Math.ceil(2.5 * blur);
        float[] share = new float[2 * reach + 1];
        float all = 0;
        for (int i = -reach; i <= reach; i++) all += share[i + reach] = (float) Math.exp(-i * i / (2 * blur * blur));
        float[] out = new float[in.length];
        for (int i = 0; i < in.length; i++) {
            float sum = 0;
            for (int k = -reach; k <= reach; k++) {
                int at = i + k * step;
                sum += share[k + reach] * in[at < 0 || at >= in.length ? i : at];
            }
            out[i] = sum / all;
        }
        return out;
    }
}
