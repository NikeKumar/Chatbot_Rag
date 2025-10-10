import java.awt.; import java.awt.event.; import java.awt.geom.; import java.util.; import javax.swing.*;

/**

AnimatedHeart.java

A single-file Java Swing program that draws an attractive, animated heart

with a pulsing scale, glow and twinkling sparkles.

This version uses only widely-supported Java2D APIs and avoids less-portable

constructors so it should compile cleanly on Java 6/7/8+.

Compile: javac AnimatedHeart.java

Run:     java AnimatedHeart */ public class AnimatedHeart extends JPanel { private static final int WIDTH = 800; private static final int HEIGHT = 600;

private double pulse = 0.0; // animation phase private java.util.List<Sparkle> sparkles = new ArrayList<Sparkle>(); private Random rand = new Random();

public AnimatedHeart() { setPreferredSize(new Dimension(WIDTH, HEIGHT)); setBackground(new Color(18, 10, 28)); // deep background

// create some sparkles with random parameters
 for (int i = 0; i < 40; i++) {
     double phase = rand.nextDouble() * Math.PI * 2;
     double radius = 0.2 + rand.nextDouble() * 0.8;
     sparkles.add(new Sparkle(phase, radius));
 }

 // Timer for animation (~60 FPS)
 Timer timer = new Timer(16, new ActionListener() {
     public void actionPerformed(ActionEvent e) {
         pulse += 0.06; // speed of pulse
         if (pulse > Math.PI * 2) pulse -= Math.PI * 2;
         for (Sparkle s : sparkles) s.update(pulse);
         repaint();
     }
 });
 timer.start();

}

@Override protected void paintComponent(Graphics g) { super.paintComponent(g); Graphics2D g2 = (Graphics2D) g.create(); g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON); g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);

int w = getWidth();
 int h = getHeight();

 // Background base
 g2.setColor(getBackground());
 g2.fillRect(0, 0, w, h);

 // Soft vignette (draw translucent concentric ovals)
 g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 1f));
 for (int i = 0; i < 7; i++) {
     float alpha = 0.02f + i * 0.03f;
     int ow = (int) (w * (1.0 - i * 0.07));
     int oh = (int) (h * (1.0 - i * 0.07));
     g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha));
     g2.setColor(new Color(6, 4, 10));
     g2.fillOval((w - ow) / 2, (h - oh) / 2, ow, oh);
 }
 g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 1f));

 // Heart path (parametric)
 Shape heart = createHeartShape(w, h);

 // Pulse scale based on sine
 double scale = 1.0 + 0.07 * Math.sin(pulse * 2.0);

 AffineTransform at = new AffineTransform();
 at.translate(w / 2.0, h / 2.0 - 20);
 at.scale(scale, scale);
 at.translate(-w / 2.0, -h / 2.0 + 20);
 Shape pulsingHeart = at.createTransformedShape(heart);

 // Glowing shadow (multiple strokes)
 for (int i = 10; i >= 1; i--) {
     float alpha = 0.02f * i;
     g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha));
     g2.setStroke(new BasicStroke(4f * i, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
     g2.setPaint(new Color(255, 40, 85));
     g2.draw(pulsingHeart);
 }

 // Heart fill: vertical gradient (simple and portable)
 Rectangle2D bounds = pulsingHeart.getBounds2D();
 GradientPaint gp = new GradientPaint((float) bounds.getCenterX(), (float) bounds.getMinY(), new Color(255, 200, 230),
         (float) bounds.getCenterX(), (float) bounds.getMaxY(), new Color(160, 0, 60));
 g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 1f));
 g2.setPaint(gp);
 g2.fill(pulsingHeart);

 // Glossy highlight (ellipse clipped to heart)
 Ellipse2D.Double highlight = new Ellipse2D.Double(bounds.getX() + bounds.getWidth() * 0.15,
         bounds.getY() + bounds.getHeight() * 0.05, bounds.getWidth() * 0.55, bounds.getHeight() * 0.45);
 Area highlightArea = new Area(highlight);
 highlightArea.intersect(new Area(pulsingHeart));

 g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.35f));
 g2.setPaint(new GradientPaint((float) bounds.getCenterX(), (float) bounds.getMinY(), new Color(255, 255, 255, 200),
         (float) bounds.getCenterX(), (float) bounds.getMaxY(), new Color(255, 255, 255, 10)));
 g2.fill(highlightArea);

 // Inner stroke to define edges
 g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.95f));
 g2.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
 g2.setPaint(new Color(70, 0, 30, 180));
 g2.draw(pulsingHeart);

 // Draw sparkles
 drawSparkles(g2, bounds);

 // Caption
 g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.95f));
 g2.setFont(new Font("SansSerif", Font.BOLD, 20));
 String text = "Feel the beat ❤"; // unicode heart
 FontMetrics fm = g2.getFontMetrics();
 int tx = (int) ((w - fm.stringWidth(text)) / 2);
 int ty = (int) (h * 0.9);
 g2.setPaint(new Color(255, 200, 230, 200));
 g2.drawString(text, tx, ty);

 g2.dispose();

}

private Shape createHeartShape(int w, int h) { GeneralPath path = new GeneralPath(); double scale = Math.min(w, h) / 40.0; boolean first = true; for (double t = 0; t <= Math.PI * 2 + 0.001; t += 0.02) { double x = 16 * Math.pow(Math.sin(t), 3); double y = 13 * Math.cos(t) - 5 * Math.cos(2 * t) - 2 * Math.cos(3 * t) - Math.cos(4 * t); double sx = x * scale + w / 2.0; double sy = -y * scale + h / 2.0; if (first) { path.moveTo(sx, sy); first = false; } else { path.lineTo(sx, sy); } } path.closePath(); return path; }

private void drawSparkles(Graphics2D g2, Rectangle2D heartBounds) { double cx = heartBounds.getCenterX(); double cy = heartBounds.getCenterY(); double rx = heartBounds.getWidth() * 0.7; double ry = heartBounds.getHeight() * 0.7;

for (Sparkle s : sparkles) {
     double angle = s.angle + pulse * (0.5 + s.speed);
     double r = 0.6 + 0.4 * Math.sin(pulse * 1.5 + s.phase);
     double x = cx + Math.cos(angle) * rx * s.radius * r;
     double y = cy + Math.sin(angle) * ry * s.radius * r - heartBounds.getHeight() * 0.05 * Math.abs(Math.cos(angle / 2));

     float size = (float) (1.5 + 4 * s.brightness);
     float alpha = (float) (0.2 + 0.8 * s.brightness);

     // glow rings
     for (int i = 4; i >= 1; i--) {
         float a = alpha * (0.12f * i);
         g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, a));
         int ca = Math.min(255, (int) (255 * a));
         g2.setPaint(new Color(255, 220, 245, ca));
         double si = size * i * 1.2;
         g2.fill(new Ellipse2D.Double(x - si / 2, y - si / 2, si, si));
     }

     // core
     g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 1f));
     g2.setPaint(Color.WHITE);
     g2.fill(new Ellipse2D.Double(x - size * 0.5, y - size * 0.5, size, size));
 }

}

// Sparkle helper class private class Sparkle { double phase; double radius; double angle; double brightness; double speed;

Sparkle(double phase, double radius) {
     this.phase = phase;
     this.radius = radius;
     this.angle = rand.nextDouble() * Math.PI * 2;
     this.brightness = 0.5 + rand.nextDouble() * 0.5;
     this.speed = 0.2 + rand.nextDouble() * 0.8;
 }

 void update(double pulse) {
     this.brightness = 0.4 + 0.6 * Math.abs(Math.sin(pulse * (0.8 + 0.6 * speed) + phase));
     this.angle += 0.004 * speed;
 }

}

public static void main(String[] args) { SwingUtilities.invokeLater(new Runnable() { public void run() { JFrame frame = new JFrame("Animated Heart"); frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE); frame.setContentPane(new AnimatedHeart()); frame.pack(); frame.setLocationRelativeTo(null); frame.setVisible(true); } }); } }


