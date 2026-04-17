package a;

import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.border.TitledBorder;
import java.awt.*;
import java.awt.event.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.List;

public class Main extends JFrame {
    private final Color DARK_BG = new Color(45, 45, 45);
    private final Color DARK_TEXT = new Color(220, 220, 220);
    private final Color LIGHT_BG = new Color(240, 240, 240);
    private final Color LIGHT_TEXT = Color.BLACK;

    // --- 多語系管理器 ---
    class LanguageManager {
        private String currentLang = "zh";
        private Map<String, Map<String, String>> dict = new HashMap<>();
        public LanguageManager() {
            Map<String, String> zh = new HashMap<>();
            zh.put("file", "檔案"); zh.put("edit", "編輯"); zh.put("canvas", "畫布");
            zh.put("save", "儲存為 PNG"); zh.put("exit", "結束");
            zh.put("undo", "撤銷"); zh.put("redo", "重做"); zh.put("clear", "清除圖層");
            zh.put("resize", "畫布大小"); zh.put("theme", "切換黑夜/白天"); zh.put("lang", "切換語言 (EN)");
            zh.put("addL", "新增圖層"); zh.put("delL", "刪除圖層"); zh.put("color", "顏色選擇"); zh.put("size", "筆觸粗細:");
            zh.put("input", "請輸入文字:");
            dict.put("zh", zh);
            Map<String, String> en = new HashMap<>();
            en.put("file", "File"); en.put("edit", "Edit"); en.put("canvas", "Canvas");
            en.put("save", "Save as PNG"); en.put("exit", "Exit");
            en.put("undo", "Undo"); en.put("redo", "Redo"); en.put("clear", "Clear Layer");
            en.put("resize", "Resize Canvas"); en.put("theme", "Toggle Dark/Light"); en.put("lang", "Switch Language (中文)");
            en.put("addL", "Add Layer"); en.put("delL", "Delete Layer"); en.put("color", "Color"); en.put("size", "Size:");
            en.put("input", "Enter text:");
            dict.put("en", en);
        }
        public String get(String key) { return dict.get(currentLang).get(key); }
        public void toggle() { currentLang = currentLang.equals("zh") ? "en" : "zh"; }
    }

    private LanguageManager lang = new LanguageManager();
    private boolean isDarkMode = false; // 預設白天
    private int canvasWidth = 1200, canvasHeight = 800;

    class Layer {
        BufferedImage image; String name; boolean visible = true;
        public Layer(String name, int w, int h) {
            this.name = name; this.image = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        }
        @Override public String toString() { return name + (visible ? "" : " [OFF]"); }
    }

    private List<Layer> layers = new ArrayList<>();
    private int activeLayerIndex = 0;
    private Stack<List<BufferedImage>> undoStack = new Stack<>(), redoStack = new Stack<>();
    private Color currentColor = Color.BLACK;
    private int strokeSize = 5;
    private String currentTool = "Pencil";
    private int startX, startY, curX, curY;
    private boolean isDragging = false;

    private DefaultListModel<Layer> layerListModel = new DefaultListModel<>();
    private JList<Layer> layerJList = new JList<>(layerListModel);
    private JPanel canvas, rightPanel, bottom;
    private JToolBar sideBar;
    private JMenuBar menuBar;
    private JMenu mFile, mEdit, mCanvas;
    private JMenuItem miSave, miExit, miUndo, miRedo, miResize, miTheme, miLang;
    private JButton btnAddLayer, btnDelLayer, btnColor;
    private JLabel lblSize;
    private JSlider szS;

    public Main() {
        setTitle("Java Paint 2026 - Fixed Menu & Settings");
        setSize(1400, 900);
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setLocationRelativeTo(null);
        
        initCanvas(canvasWidth, canvasHeight);
        createMenuBar();
        initUI();
        setupHotkeys();
        applyTheme(); 
        updateLanguageUI(); // 確保文字正確載入
    }

    private void setupHotkeys() {
        InputMap im = getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW);
        ActionMap am = getRootPane().getActionMap();
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_Z, InputEvent.CTRL_DOWN_MASK), "undo");
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_Y, InputEvent.CTRL_DOWN_MASK), "redo");
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_DELETE, 0), "clear");
        am.put("undo", new AbstractAction() { @Override public void actionPerformed(ActionEvent e) { undo(); canvas.repaint(); } });
        am.put("redo", new AbstractAction() { @Override public void actionPerformed(ActionEvent e) { redo(); canvas.repaint(); } });
        am.put("clear", new AbstractAction() { @Override public void actionPerformed(ActionEvent e) { clearActiveLayer(); } });
    }

    private void initCanvas(int w, int h) {
        layers.clear(); layerListModel.clear();
        Layer bg = new Layer("Background", w, h);
        Graphics2D g = bg.image.createGraphics();
        g.setColor(Color.WHITE); g.fillRect(0, 0, w, h); g.dispose();
        layers.add(bg); layerListModel.addElement(bg);
    }

    private void createMenuBar() {
        menuBar = new JMenuBar();
        mFile = new JMenu(); mEdit = new JMenu(); mCanvas = new JMenu();
        
        miSave = new JMenuItem(); miSave.addActionListener(e -> saveAsImage());
        miExit = new JMenuItem(); miExit.addActionListener(e -> System.exit(0));
        mFile.add(miSave); mFile.addSeparator(); mFile.add(miExit);

        miUndo = new JMenuItem(); miUndo.addActionListener(e -> { undo(); canvas.repaint(); });
        miRedo = new JMenuItem(); miRedo.addActionListener(e -> { redo(); canvas.repaint(); });
        mEdit.add(miUndo); mEdit.add(miRedo);

        miResize = new JMenuItem(); miResize.addActionListener(e -> resizeCanvasDialog());
        miTheme = new JMenuItem(); miTheme.addActionListener(e -> toggleTheme());
        miLang = new JMenuItem(); miLang.addActionListener(e -> { lang.toggle(); updateLanguageUI(); });
        mCanvas.add(miResize); mCanvas.add(miTheme); mCanvas.add(miLang);

        menuBar.add(mFile); menuBar.add(mEdit); menuBar.add(mCanvas);
        setJMenuBar(menuBar);
    }

    private void initUI() {
        canvas = new JPanel() {
            @Override protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                Graphics2D g2d = (Graphics2D) g;
                g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                for (int i = layers.size() - 1; i >= 0; i--) {
                    if (layers.get(i).visible) g2d.drawImage(layers.get(i).image, 0, 0, null);
                }
                if (isDragging && isShapeTool(currentTool)) {
                    g2d.setColor(currentColor);
                    g2d.setStroke(new BasicStroke((float)strokeSize, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    drawShape(g2d, startX, startY, curX, curY);
                }
            }
            @Override public Dimension getPreferredSize() { return new Dimension(canvasWidth, canvasHeight); }
        };

        sideBar = new JToolBar(JToolBar.VERTICAL);
        sideBar.setFloatable(false);
        String[][] tools = {{"Pencil", "✎"}, {"Spray", "☁"}, {"Eraser", "▣"}, {"Text", "A"}, {"Line", "╱"}, {"Rect", "▭"}, {"Oval", "○"}};
        for (String[] t : tools) sideBar.add(createToolBtn(t[0], t[1]));
        
        sideBar.addSeparator();
        sideBar.add(createFuncBtn("Undo", "⤺", e -> { undo(); canvas.repaint(); }));
        sideBar.add(createFuncBtn("Redo", "⤻", e -> { redo(); canvas.repaint(); }));
        sideBar.add(createFuncBtn("Clear", "🗑", e -> clearActiveLayer()));

        rightPanel = new JPanel(new BorderLayout());
        btnAddLayer = new JButton(); btnAddLayer.addActionListener(e -> addLayer());
        btnDelLayer = new JButton(); btnDelLayer.addActionListener(e -> deleteLayer());
        JPanel lpBtns = new JPanel(new GridLayout(2, 1));
        lpBtns.add(btnAddLayer); lpBtns.add(btnDelLayer);
        rightPanel.add(new JScrollPane(layerJList), BorderLayout.CENTER);
        rightPanel.add(lpBtns, BorderLayout.SOUTH);
        layerJList.addListSelectionListener(e -> activeLayerIndex = layerJList.getSelectedIndex());

        bottom = new JPanel(new FlowLayout(FlowLayout.LEFT));
        btnColor = new JButton(); btnColor.addActionListener(e -> {
            Color c = JColorChooser.showDialog(null, lang.get("color"), currentColor);
            if (c != null) { currentColor = c; btnColor.setBackground(c); }
        });
        lblSize = new JLabel();
        szS = new JSlider(1, 100, strokeSize);
        szS.addChangeListener(e -> strokeSize = szS.getValue());
        bottom.add(btnColor); bottom.add(lblSize); bottom.add(szS);

        MouseAdapter ma = new MouseAdapter() {
            public void mousePressed(MouseEvent e) {
                if (activeLayerIndex == -1) return;
                saveHistory(undoStack); redoStack.clear();
                startX = e.getX(); startY = e.getY(); isDragging = true;
                if (currentTool.equals("Text")) drawText(e.getX(), e.getY());
                canvas.repaint();
            }
            public void mouseDragged(MouseEvent e) {
                curX = e.getX(); curY = e.getY();
                if (currentTool.equals("Pencil") || currentTool.equals("Eraser")) {
                    drawToActive(g -> { setupGraphics(g); g.drawLine(startX, startY, curX, curY); });
                    startX = curX; startY = curY;
                } else if (currentTool.equals("Spray")) drawToActive(g -> spray(g, e.getX(), e.getY()));
                canvas.repaint();
            }
            public void mouseReleased(MouseEvent e) { isDragging = false;
                if (isShapeTool(currentTool)) drawToActive(g -> { setupGraphics(g); drawShape(g, startX, startY, e.getX(), e.getY()); });
                canvas.repaint();
            }
        };
        canvas.addMouseListener(ma); canvas.addMouseMotionListener(ma);

        add(sideBar, BorderLayout.WEST);
        add(new JScrollPane(canvas), BorderLayout.CENTER);
        add(rightPanel, BorderLayout.EAST);
        add(bottom, BorderLayout.SOUTH);
    }

    private void updateLanguageUI() {
        // 選單文字更新
        mFile.setText(lang.get("file"));
        mEdit.setText(lang.get("edit"));
        mCanvas.setText(lang.get("canvas"));
        miSave.setText(lang.get("save"));
        miExit.setText(lang.get("exit"));
        miUndo.setText(lang.get("undo"));
        miRedo.setText(lang.get("redo"));
        miResize.setText(lang.get("resize"));
        miTheme.setText(lang.get("theme"));
        miLang.setText(lang.get("lang"));

        // 按鈕與標籤更新
        btnAddLayer.setText(lang.get("addL"));
        btnDelLayer.setText(lang.get("delL"));
        btnColor.setText(lang.get("color"));
        lblSize.setText(lang.get("size"));
        
        // 刷新圖層面板邊框文字
        rightPanel.setBorder(new TitledBorder(lang.get("addL").split(" ")[0]));
        revalidate();
    }

    private void toggleTheme() { isDarkMode = !isDarkMode; applyTheme(); }

    private void applyTheme() {
        Color bg = isDarkMode ? DARK_BG : LIGHT_BG;
        Color fg = isDarkMode ? DARK_TEXT : LIGHT_TEXT;
        menuBar.setBackground(bg); sideBar.setBackground(bg); bottom.setBackground(bg); rightPanel.setBackground(bg);
        layerJList.setBackground(isDarkMode ? Color.BLACK : Color.WHITE); layerJList.setForeground(fg);
        SwingUtilities.updateComponentTreeUI(this);
    }

    private void clearActiveLayer() {
        if (activeLayerIndex < 0) return;
        saveHistory(undoStack);
        drawToActive(g -> {
            if (activeLayerIndex == layers.size() - 1) {
                g.setComposite(AlphaComposite.Src); g.setColor(Color.WHITE);
                g.fillRect(0, 0, canvasWidth, canvasHeight);
            } else {
                g.setComposite(AlphaComposite.Clear);
                g.fillRect(0, 0, canvasWidth, canvasHeight);
            }
        });
        canvas.repaint();
    }

    private void undo() { if (!undoStack.isEmpty()) { saveHistory(redoStack); restore(undoStack.pop()); } }
    private void redo() { if (!redoStack.isEmpty()) { saveHistory(undoStack); restore(redoStack.pop()); } }

    private void saveHistory(Stack<List<BufferedImage>> stack) {
        List<BufferedImage> snap = new ArrayList<>();
        for (Layer l : layers) {
            BufferedImage copy = new BufferedImage(l.image.getWidth(), l.image.getHeight(), l.image.getType());
            copy.getGraphics().drawImage(l.image, 0, 0, null); snap.add(copy);
        }
        stack.push(snap);
    }

    private void restore(List<BufferedImage> snap) {
        if (snap.size() != layers.size()) return;
        for (int i = 0; i < snap.size(); i++) {
            Graphics2D g = layers.get(i).image.createGraphics();
            g.setComposite(AlphaComposite.Src); g.drawImage(snap.get(i), 0, 0, null); g.dispose();
        }
    }

    private void setupGraphics(Graphics2D g) {
        if (currentTool.equals("Eraser")) {
            g.setComposite(activeLayerIndex == layers.size()-1 ? AlphaComposite.SrcOver : AlphaComposite.Clear);
            g.setColor(activeLayerIndex == layers.size()-1 ? Color.WHITE : new Color(0,0,0,0));
        } else { g.setComposite(AlphaComposite.SrcOver); g.setColor(currentColor); }
        g.setStroke(new BasicStroke((float)strokeSize, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
    }

    private void drawToActive(java.util.function.Consumer<Graphics2D> action) {
        if (activeLayerIndex < 0 || activeLayerIndex >= layers.size()) return;
        Graphics2D g = layers.get(activeLayerIndex).image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        action.accept(g); g.dispose();
    }

    private void drawShape(Graphics2D g, int x1, int y1, int x2, int y2) {
        int x = Math.min(x1, x2), y = Math.min(y1, y2), w = Math.abs(x1 - x2), h = Math.abs(y1 - y2);
        switch (currentTool) {
            case "Line" -> g.drawLine(x1, y1, x2, y2);
            case "Rect" -> g.drawRect(x, y, w, h);
            case "Oval" -> g.drawOval(x, y, w, h);
        }
    }

    private void spray(Graphics2D g, int x, int y) {
        g.setComposite(AlphaComposite.SrcOver); g.setColor(currentColor);
        Random r = new Random();
        for (int i = 0; i < 20; i++) g.fillRect(x + r.nextInt(strokeSize+10)-5, y + r.nextInt(strokeSize+10)-5, 1, 1);
    }

    private void drawText(int x, int y) {
        String t = JOptionPane.showInputDialog(lang.get("input"));
        if (t != null) drawToActive(g -> { g.setColor(currentColor); g.setFont(new Font("Arial", Font.PLAIN, strokeSize*2)); g.drawString(t, x, y); });
    }

    private void saveAsImage() {
        JFileChooser fc = new JFileChooser();
        if (fc.showSaveDialog(this) == JFileChooser.APPROVE_OPTION) {
            BufferedImage out = new BufferedImage(canvasWidth, canvasHeight, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = out.createGraphics();
            for (int i = layers.size()-1; i >= 0; i--) if (layers.get(i).visible) g.drawImage(layers.get(i).image, 0, 0, null);
            g.dispose();
            try { ImageIO.write(out, "PNG", fc.getSelectedFile()); } catch (IOException ex) { ex.printStackTrace(); }
        }
    }

    private void resizeCanvasDialog() {
        String wStr = JOptionPane.showInputDialog(lang.get("resize") + " (W):", canvasWidth);
        String hStr = JOptionPane.showInputDialog(lang.get("resize") + " (H):", canvasHeight);
        if (wStr != null && hStr != null) {
            try {
                canvasWidth = Integer.parseInt(wStr); canvasHeight = Integer.parseInt(hStr);
                initCanvas(canvasWidth, canvasHeight); canvas.revalidate(); canvas.repaint();
            } catch (Exception e) {}
        }
    }

    private void addLayer() { saveHistory(undoStack); Layer nl = new Layer("Layer " + (layers.size() + 1), canvasWidth, canvasHeight); layers.add(0, nl); layerListModel.insertElementAt(nl, 0); canvas.repaint(); }
    private void deleteLayer() { if (layers.size() > 1) { saveHistory(undoStack); layers.remove(activeLayerIndex); layerListModel.remove(activeLayerIndex); canvas.repaint(); } }
    private boolean isShapeTool(String t) { return t.equals("Line") || t.equals("Rect") || t.equals("Oval"); }

    private JButton createToolBtn(String name, String label) {
        JButton b = new JButton(label); b.addActionListener(e -> currentTool = name);
        b.setToolTipText(name); return b;
    }

    private JButton createFuncBtn(String name, String label, ActionListener al) {
        JButton b = new JButton(label); b.addActionListener(al);
        b.setToolTipText(name); return b;
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new Main().setVisible(true));
    }
}