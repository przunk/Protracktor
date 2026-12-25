// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
//
// A phone capture under a one- or two-line caption, 1080x1920, for Play's phone screenshots.
// java -Djava.awt.headless=true scripts/FrameStoreScreenshots.java "Caption" capture.png out.png [px to drop from the capture's top] [and from its bottom]
import java.awt.*;
import java.awt.font.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.*;
import javax.imageio.ImageIO;

public class FrameStoreScreenshots {
    static final int W = 1080, H = 1920, HEAD = 346;   // the caption's room: 18% of the height, Play allows 20%

    public static void main(String[] a) throws Exception {
        BufferedImage in = ImageIO.read(new File(a[1]));
        int drop = a.length > 3 ? Integer.parseInt(a[3]) : 0;
        int foot = a.length > 4 ? Integer.parseInt(a[4]) : 0;
        in = in.getSubimage(0, drop, in.getWidth(), in.getHeight() - drop - foot);
        BufferedImage out = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);   // no alpha: Play refuses it
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setPaint(new GradientPaint(0, 0, new Color(0x05070C), 0, H, new Color(0x10182A)));
        g.fillRect(0, 0, W, H);

        // The caption: as large as fits in two lines, balanced, centred in its room.
        Font base = Font.createFont(Font.TRUETYPE_FONT, new File("/usr/share/fonts/truetype/ubuntu/Ubuntu-B.ttf")).deriveFont(Font.BOLD);
        FontRenderContext frc = g.getFontRenderContext();
        java.util.List<String> lines = null; float size = 78;
        for (; size >= 48; size -= 2) { lines = wrap(a[0], base.deriveFont(size), frc, W - 150); if (lines.size() <= 2) break; }
        if (lines.size() > 2) throw new IllegalArgumentException("the caption does not fit in two lines");
        Font font = base.deriveFont(size); float step = size * 1.2f;
        float y = (HEAD - step * lines.size()) / 2 + size * .95f;
        g.setFont(font); g.setColor(Color.WHITE);
        for (String line : lines) {
            float w = (float) font.getStringBounds(line, frc).getWidth();
            g.drawString(line, (W - w) / 2, y); y += step;
        }

        // The capture: whole, scaled to the room that is left, its corners rounded, standing on the lower edge.
        double scale = (H - HEAD) / (double) in.getHeight();
        double w = in.getWidth() * scale, x = (W - w) / 2;
        Shape card = new RoundRectangle2D.Double(x, HEAD, w, H - HEAD + 60, 56, 56);
        g.setColor(new Color(0x00E7E8)); g.setStroke(new BasicStroke(6)); g.draw(card);
        g.setClip(card);
        g.drawImage(in, new AffineTransform(scale, 0, 0, scale, x, HEAD), null);
        g.dispose();
        ImageIO.write(out, "png", new File(a[2]));
        System.out.println(a[2] + "  " + lines + "  " + (int) size + " px");
    }

    /** Fewest lines, and of those the most even. */
    static java.util.List<String> wrap(String text, Font font, FontRenderContext frc, double room) {
        if (font.getStringBounds(text, frc).getWidth() <= room) return java.util.List.of(text);
        String[] words = text.split(" "); java.util.List<String> best = null; double even = Double.MAX_VALUE;
        for (int i = 1; i < words.length; i++) {
            String one = String.join(" ", Arrays.copyOfRange(words, 0, i)), two = String.join(" ", Arrays.copyOfRange(words, i, words.length));
            double p = font.getStringBounds(one, frc).getWidth(), q = font.getStringBounds(two, frc).getWidth();
            if (Math.max(p, q) <= room && Math.max(p, q) < even) { even = Math.max(p, q); best = java.util.List.of(one, two); }
        }
        return best != null ? best : java.util.List.of(words);
    }
}
