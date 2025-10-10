import java.awt.; import java.awt.event.; import java.awt.geom.; import java.util.; import javax.swing.*;

/**

AnimatedHeart.java

A single-file Java Swing program that draws an attractive, animated heart

with a pulsing scale, soft radial gradient, and twinkling sparkles.

Saves as AnimatedHeart.java. Compile with:

javac AnimatedHeart.java

Run with:

java AnimatedHeart

Works on Java 8+ (uses Swing and Java2D). */ public class AnimatedHeart extends JPanel { private static final int WIDTH = 800; private static final int HEIGHT = 600;

private double pulse = 0; // 0..1 pulse phase private final java.util.List<Sparkle> sparkles = new ArrayList<>(); private final Random rand = new Random();

public AnimatedHeart() { setPreferredSize(new Dimension(WIDTH, HEIGHT)); setBackground(new Color(18, 10, 28)); // deep background

// create some sparkles with random phases
 for (int i = 0; i < 40; i++) {
     sparkles.add(new Sparkle(rand.nextDouble(), 0.2 + rand.nextDouble() * 0.8));
 }

 // Timer for animation (60 FPS-ish)
 Timer timer = new Timer(16, e -> {
     pulse += 0.02; // speed of pulse
     if (pulse > Math.PI * 2) pulse -= Math.PI * 2;
     for (Sparkle s : sparkles) s.update();
     repaint();
 });
 timer.start();

 // Smooth rendering hint toggling on resize
 addComponentListener(new ComponentAdapter() {
     @Override
     public void componentResized(ComponentEvent e) {
         repaint();
     }
 });

}

@Override protected void paintComponent(Graphics g) { super.paintComponent(g); Graphics2D g2 = (Graphics2D) g.create(); g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON); g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);

int w = getWidth();
 int h = getHeight();

 // Draw subtle vignette background gradient
 Paint old = g2.getPaint();
 Point2D center = new Point2D.Float(w/2f, h/2f);
 float radius = Math.max(w, h) * 0.7f;
 float[] dist = {0f, 1f};
 Color[] colors = {new Color(30, 16, 48), new Color(6, 4, 10)};
 RadialGradientPaint bg = new RadialGradientPaint(center, radius, dist, colors);
 g2.setPaint(bg);
 g2.fillRect(0, 0, w, h);
 g2.setPaint(old);

 // Heart path (parametric) centered
 Shape heart = createHeartShape(w, h);

 // Pulse scale based on sine function
 double scale = 1.0 + 0.06 * Math.sin(pulse * 2.0); // subtle pulse

 AffineTransform at = new AffineTransform();
 at.translate(w/2.0, h/2.0 - 20);
 at.scale(scale, scale);
 at.translate(-w/2.0, -h/2.0 + 20);
 Shape pulsingHeart = at.createTransformedShape(heart);

 // Draw glowing shadow (multiple enlarging strokes)
 for (int i = 8; i >= 1; i--) {
     float alpha = (float) (0.03 * i);
     g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha));
     g2.setStroke(new BasicStroke(40f * i / 8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
     g2.setPaint(new Color(255, 40, 85));
     g2.draw(pulsingHeart);
 }

 // Heart gradient fill (radial pink-to-red)
 Rectangle bounds = pulsingHeart.getBounds();
 Point2D heartCenter = new Point2D.Float((float)bounds.getCenterX(), (float)bounds.getCenterY());
 float heartRadius = Math.max(bounds.width, bounds.height) * 0.6f;
 float[] fractions = {0f, 0.8f, 1f};
 Color[] heartColors = {new Color(255, 200, 230), new Color(255, 64, 129), new Color(160, 0, 60)};
 RadialGradientPaint rg = new RadialGradientPaint(heartCenter, heartRadius, fractions, heartColors, MultipleGradientPaint.CycleMethod.NO_CYCLE);
 g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 1f));
 g2.setPaint(rg);
 g2.fill(pulsingHeart);

 // Add a glossy highlight using an overlay path
 Shape highlight = createHeartHighlight(pulsingHeart.getBounds2D());
 g2.setPaint(new GradientPaint((float)bounds.getCenterX(), (float)bounds.getMinY(), new Color(255,255,255,180), (float)bounds.getCenterX(), (float)bounds.getMaxY(), new Color(255,255,255,10)));
 g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.35f));
 g2.fill(highlight);

 // Add inner stroke to define edges
 g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.9f));
 g2.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
 g2.setPaint(new Color(70, 0, 30, 180));
 g2.draw(pulsingHeart);

 // Draw sparkles around the heart
 drawSparkles(g2, pulsingHeart.getBounds2D());

 // Optional caption
 g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.9f));
 g2.setFont(new Font("SansSerif", Font.BOLD, 20));
 String text = "Feel the beat ❤️";
 FontMetrics fm = g2.getFontMetrics();
 int tx = (w - fm.stringWidth(text)) / 2;
 int ty = (int)(h * 0.9);
 g2.setPaint(new Color(255,200,230,200));
 g2.drawString(text, tx, ty);

 g2.dispose();

}

private Shape createHeartShape(int w, int h) { // Use the classic parametric heart curve scaled to viewport GeneralPath path = new GeneralPath(); double scale = Math.min(w, h) / 40.0; // tune scale boolean first = true; for (double t = 0; t <= Math.PI * 2 + 0.001; t += 0.02) { double x = 16 * Math.pow(Math.sin(t), 3); double y = 13 * Math.cos(t) - 5 * Math.cos(2 * t) - 2 * Math.cos(3 * t) - Math.cos(4 * t); double sx = x * scale + w/2.0; double sy = -y * scale + h/2.0; if (first) { path.moveTo(sx, sy); first = false; } else { path.lineTo(sx, sy); } } path.closePath(); return path; }

private Shape createHeartHighlight(Rectangle2D bounds) { // Create an oval-ish highlight that sits on the upper-left of the heart double bx = bounds.getX(); double by = bounds.getY(); double bw = bounds.getWidth(); double bh = bounds.getHeight(); Ellipse2D.Double e = new Ellipse2D.Double(bx + bw0.15, by + bh0.05, bw0.55, bh0.45); Area a = new Area(e); // clip to heart area by shrinking slightly Ellipse2D.Double clip = new Ellipse2D.Double(bx + bw0.05, by + bh0.2, bw0.9, bh0.9); a.intersect(new Area(clip)); return a; }

private void drawSparkles(Graphics2D g2, Rectangle2D heartBounds) { // Draw sparkles with positions around the heart bounds double cx = heartBounds.getCenterX(); double cy = heartBounds.getCenterY(); double rx = heartBounds.getWidth() * 0.7; double ry = heartBounds.getHeight() * 0.7;

for (Sparkle s : sparkles) {
     double angle = s.angle + pulse * (0.5 + s.speed);
     double r = 0.6 + 0.4 * Math.sin(pulse*1.5 + s.phase);
     double x = cx + Math.cos(angle) * rx * s.radius * r;
     double y = cy + Math.sin(angle) * ry * s.radius * r - heartBounds.getHeight()*0.05 * Math.abs(Math.cos(angle/2));

     float size = (float) (1.5 + 4 * s.brightness);
     float alpha = (float) (0.2 + 0.8 * s.brightness);

     g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha));
     // small glow
     for (int i = 4; i >= 1; i--) {
         float a = alpha * (0.12f * i);
         g2.setPaint(new Color(255, 220, 245, (int)(255 * a)));
         g2.fill(new Ellipse2D.Double(x - size*i*0.6, y - size*i*0.6, size*i*1.2, size*i*1.2));
     }
     // core
     g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 1f));
     g2.setPaint(Color.WHITE);
     g2.fill(new Ellipse2D.Double(x - size*0.5, y - size*0.5, size, size));
 }

}

// Inner class representing a sparkle private class Sparkle { double phase;   // random offset double radius;  // 0..1 distance from center double angle;   // base angle double brightness; // 0..1 double speed;   // angular speed multiplier

Sparkle(double phase, double radius) {
     this.phase = phase * Math.PI * 2;
     this.radius = radius;
     this.angle = rand.nextDouble() * Math.PI * 2;
     this.brightness = 0.3 + rand.nextDouble() * 0.7;
     this.speed = 0.2 + rand.nextDouble() * 0.8;
 }

 void update() {
     // subtle flicker
     brightness = 0.4 + 0.6 * Math.abs(Math.sin(pulse * (0.8 + 0.6*speed) + phase));
     // slowly drift angle
     angle += 0.004 * speed;
 }

}

public static void main(String[] args) { SwingUtilities.invokeLater(() -> { JFrame frame = new JFrame("Animated Heart"); frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE); frame.setContentPane(new AnimatedHeart()); frame.pack(); frame.setLocationRelativeTo(null); frame.setVisible(true); }); } }


