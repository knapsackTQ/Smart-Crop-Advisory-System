import javax.swing.*;
import javax.swing.border.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.awt.event.*;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.sql.*;
import java.util.Vector;

public class SmartCropAdvisory extends JFrame {

    private String currentUser = null;
    private JTabbedPane tabbedPane;
    private JTable recTable;

    private static String environmentValue(String name, String fallback) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? fallback : value;
    }

    static String databaseUrl() {
        return String.format(
                "jdbc:mysql://%s:%s/%s?useSSL=false&serverTimezone=UTC",
                environmentValue("DB_HOST", "localhost"),
                environmentValue("DB_PORT", "3306"),
                environmentValue("DB_NAME", "cropsystem"));
    }

    static String databaseUser() {
        return environmentValue("DB_USER", "root");
    }

    static String databasePassword() {
        return environmentValue("DB_PASSWORD", "");
    }

    // ---- Login dialog ----
    static class LoginDialog extends JDialog {
        boolean ok = false;
        final JTextField userField = new JTextField(20);
        final JPasswordField passField = new JPasswordField(20);

        LoginDialog(Frame owner) {
            super(owner, "Login", true);
            setResizable(false);
            setSize(520, 300);
            setLocationRelativeTo(owner);
            JPanel bg = new JPanel(new GridBagLayout());
            bg.setBackground(new Color(241, 244, 252));
            JPanel card = new JPanel(new GridBagLayout());
            card.setOpaque(true);
            card.setBackground(Color.WHITE);
            card.setBorder(new CompoundBorder(
                    new LineBorder(new Color(180, 200, 220), 2, true),
                    new EmptyBorder(28, 38, 28, 38)));
            GridBagConstraints gbc = new GridBagConstraints();
            gbc.insets = new Insets(14, 16, 14, 16);
            gbc.anchor = GridBagConstraints.WEST; gbc.fill = GridBagConstraints.HORIZONTAL;
            Font labelFont = new Font("Segoe UI", Font.PLAIN, 18);
            Font fieldFont = new Font("Segoe UI", Font.PLAIN, 18);

            gbc.gridx = 0; gbc.gridy = 0; gbc.weightx = 0;
            JLabel uLab = new JLabel("User");
            uLab.setFont(labelFont); card.add(uLab, gbc);
            gbc.gridx = 1; gbc.weightx = 1;
            userField.setFont(fieldFont);
            userField.setPreferredSize(new Dimension(260, 34));
            userField.setBorder(new LineBorder(new Color(190, 205, 225), 1, true));
            userField.setMargin(new Insets(6, 12, 6, 12));
            card.add(userField, gbc);

            gbc.gridx = 0; gbc.gridy = 1; gbc.weightx = 0;
            JLabel pLab = new JLabel("Password");
            pLab.setFont(labelFont); card.add(pLab, gbc);
            gbc.gridx = 1; gbc.weightx = 1;
            passField.setFont(fieldFont);
            passField.setPreferredSize(new Dimension(260, 34));
            passField.setBorder(new LineBorder(new Color(190, 205, 225), 1, true));
            passField.setMargin(new Insets(6, 12, 6, 12));
            card.add(passField, gbc);

            gbc.gridx = 0; gbc.gridy = 2; gbc.gridwidth = 2; gbc.weightx = 1;
            gbc.anchor = GridBagConstraints.CENTER; gbc.fill = GridBagConstraints.NONE;
            JPanel btns = new JPanel(new FlowLayout(FlowLayout.CENTER, 18, 4)); btns.setOpaque(false);

            JButton loginBtn = new JButton("login");
            loginBtn.setFont(new Font("Segoe UI", Font.BOLD, 18));
            loginBtn.setBackground(new Color(48, 115, 210));
            loginBtn.setForeground(Color.WHITE);
            loginBtn.setFocusPainted(false);
            loginBtn.setBorder(BorderFactory.createCompoundBorder(
                    new LineBorder(new Color(37, 97, 183), 2, true),
                    new EmptyBorder(3, 24, 3, 24)));

            JButton registerBtn = new JButton("register");
            registerBtn.setFont(new Font("Segoe UI", Font.BOLD, 18));
            registerBtn.setBackground(Color.WHITE);
            registerBtn.setForeground(new Color(48, 115, 210));
            registerBtn.setFocusPainted(false);
            registerBtn.setBorder(BorderFactory.createCompoundBorder(
                    new LineBorder(new Color(48, 115, 210), 2, true),
                    new EmptyBorder(3, 18, 3, 18)));
            btns.add(loginBtn); btns.add(registerBtn); card.add(btns, gbc); bg.add(card); setContentPane(bg);

            ActionListener submit = e -> loginBtn.doClick();
            userField.addActionListener(submit); passField.addActionListener(submit);

            loginBtn.addActionListener(e -> {
                String u = userField.getText().trim();
                String p = new String(passField.getPassword()).trim();
                if (u.isEmpty() || p.isEmpty()) {
                    JOptionPane.showMessageDialog(this, "Please enter both username and password."); return;
                }
                if (validateLogin(u, p)) { ok = true; dispose(); }
                else JOptionPane.showMessageDialog(this, "Invalid credentials.", "Login", JOptionPane.ERROR_MESSAGE);
            });

            registerBtn.addActionListener(e -> {
                RegisterDialog rd = new RegisterDialog(owner);
                rd.setVisible(true);
                if (rd.registered()) {
                    JOptionPane.showMessageDialog(this, "Registration successful! Please login.");
                    userField.setText(""); passField.setText("");
                }
            });
        }

        boolean accepted() { return ok; }

        private boolean validateLogin(String username, String password) {
            try (Connection con = DriverManager.getConnection(
                    databaseUrl(), databaseUser(), databasePassword());
                 PreparedStatement ps = con.prepareStatement("SELECT password FROM users WHERE username=? LIMIT 1")) {
                ps.setString(1, username);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next())
                        return password.equals(rs.getString("password"));
                    return false;
                }
            } catch (SQLException ex) {
                JOptionPane.showMessageDialog(this, "DB error: " + ex.getMessage()); return false;
            }
        }
    }

    // ---- Register dialog ----
    static class RegisterDialog extends JDialog {
        boolean registered = false;
        final JTextField userField = new JTextField(20);
        final JPasswordField passField = new JPasswordField(20);

        RegisterDialog(Frame owner) {
            super(owner, "Register", true);
            setResizable(false); setSize(520, 300); setLocationRelativeTo(owner);
            JPanel bg = new JPanel(new GridBagLayout());
            bg.setBackground(new Color(241, 244, 252));
            JPanel card = new JPanel(new GridBagLayout());
            card.setOpaque(true); card.setBackground(Color.WHITE);
            card.setBorder(new CompoundBorder(
                    new LineBorder(new Color(180, 200, 220), 2, true),
                    new EmptyBorder(28, 38, 28, 38)));
            GridBagConstraints gbc = new GridBagConstraints();
            gbc.insets = new Insets(14, 16, 14, 16);
            gbc.anchor = GridBagConstraints.WEST; gbc.fill = GridBagConstraints.HORIZONTAL;
            Font labelFont = new Font("Segoe UI", Font.PLAIN, 18);
            Font fieldFont = new Font("Segoe UI", Font.PLAIN, 18);
            gbc.gridx = 0; gbc.gridy = 0; gbc.weightx = 0;
            JLabel uLab = new JLabel("User");
            uLab.setFont(labelFont); card.add(uLab, gbc);
            gbc.gridx = 1; gbc.weightx = 1;
            userField.setFont(fieldFont); userField.setPreferredSize(new Dimension(260, 34));
            userField.setBorder(new LineBorder(new Color(190, 205, 225), 1, true));
            userField.setMargin(new Insets(6, 12, 6, 12)); card.add(userField, gbc);
            gbc.gridx = 0; gbc.gridy = 1; gbc.weightx = 0;
            JLabel pLab = new JLabel("Password");
            pLab.setFont(labelFont); card.add(pLab, gbc);
            gbc.gridx = 1; gbc.weightx = 1;
            passField.setFont(fieldFont);
            passField.setPreferredSize(new Dimension(260, 34));
            passField.setBorder(new LineBorder(new Color(190, 205, 225), 1, true));
            passField.setMargin(new Insets(6, 12, 6, 12)); card.add(passField, gbc);
            gbc.gridx = 0; gbc.gridy = 2; gbc.gridwidth = 2; gbc.weightx = 1;
            gbc.anchor = GridBagConstraints.CENTER; gbc.fill = GridBagConstraints.NONE;
            JPanel btns = new JPanel(new FlowLayout(FlowLayout.CENTER, 18, 4)); btns.setOpaque(false);

            JButton registerBtn = new JButton("register");
            registerBtn.setFont(new Font("Segoe UI", Font.BOLD, 18));
            registerBtn.setBackground(new Color(48, 115, 210));
            registerBtn.setForeground(Color.WHITE);
            registerBtn.setFocusPainted(false);
            registerBtn.setBorder(BorderFactory.createCompoundBorder(
                    new LineBorder(new Color(37, 97, 183), 2, true),
                    new EmptyBorder(3, 24, 3, 24)));

            JButton cancelBtn = new JButton("cancel");
            cancelBtn.setFont(new Font("Segoe UI", Font.BOLD, 18));
            cancelBtn.setBackground(Color.WHITE);
            cancelBtn.setForeground(new Color(48, 115, 210));
            cancelBtn.setFocusPainted(false);
            cancelBtn.setBorder(BorderFactory.createCompoundBorder(
                    new LineBorder(new Color(48, 115, 210), 2, true),
                    new EmptyBorder(3, 18, 3, 18)));
            btns.add(registerBtn); btns.add(cancelBtn); card.add(btns, gbc); bg.add(card); setContentPane(bg);
            ActionListener submit = e -> registerBtn.doClick();
            userField.addActionListener(submit); passField.addActionListener(submit);

            registerBtn.addActionListener(e -> {
                String u = userField.getText().trim();
                String p = new String(passField.getPassword()).trim();
                if (u.isEmpty() || p.isEmpty()) {
                    JOptionPane.showMessageDialog(this, "Please enter both username and password."); return;
                }
                if (registerUser(u, p)) {
                    JOptionPane.showMessageDialog(this, "Registered! You can login now.");
                    registered = true; dispose();
                } else {
                    JOptionPane.showMessageDialog(this, "Registration failed (user may exist).", "Register", JOptionPane.ERROR_MESSAGE);
                }
            });

            cancelBtn.addActionListener(e -> { registered = false; dispose(); });
        }

        boolean registered() { return registered; }

        private boolean registerUser(String username, String password) {
            try (Connection con = DriverManager.getConnection(
                    databaseUrl(), databaseUser(), databasePassword())) {
                try (PreparedStatement chk = con.prepareStatement("SELECT COUNT(*) FROM users WHERE username=?")) {
                    chk.setString(1, username);
                    try (ResultSet rs = chk.executeQuery()) {
                        if (rs.next() && rs.getInt(1) > 0) return false;
                    }
                }
                try (PreparedStatement ins = con.prepareStatement("INSERT INTO users(username,password) VALUES(?,?)")) {
                    ins.setString(1, username); ins.setString(2, password);
                    return ins.executeUpdate() > 0;
                }
            } catch (SQLException ex) {
                JOptionPane.showMessageDialog(this, "DB error: " + ex.getMessage());
                return false;
            }
        }
    }

    // Icon label helper
    private JLabel makeIconLabel(String path, String text, Font font) {
        JLabel lab = new JLabel(text);
        lab.setFont(font);
        lab.setForeground(new Color(35, 45, 60));
        try {
            ImageIcon ico = new ImageIcon(path);
            Image img = ico.getImage().getScaledInstance(32, 32, Image.SCALE_SMOOTH);
            lab.setIcon(new ImageIcon(img));
            lab.setIconTextGap(8);
            lab.setHorizontalTextPosition(SwingConstants.RIGHT);
            lab.setVerticalTextPosition(SwingConstants.CENTER);
        } catch (Exception ignored) {}
        return lab;
    }

    public SmartCropAdvisory(String username) {
        this.currentUser = username;
        setTitle("CropIntel-Smart Crop Advisory System");
        setMinimumSize(new Dimension(1000, 720));
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setLocationRelativeTo(null);

        tabbedPane = new JTabbedPane();
        tabbedPane.addTab("Recommendation", makeRecommendationPanel());
        tabbedPane.addTab("Dashboard", makeDashboardPanel());
        tabbedPane.addTab("Crop Requirements", makeCropRequirementsPanel());

        tabbedPane.addChangeListener(e -> {
            if (tabbedPane.getSelectedIndex() == 1) reloadDashboardData();
        });
        setContentPane(tabbedPane);
    }

    // ---------- Recommendation Panel ----------
    private JPanel makeRecommendationPanel() {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setBackground(new Color(241, 244, 252));
        GridBagConstraints ogbc = new GridBagConstraints();

        JPanel topBar = new JPanel(new BorderLayout());
        topBar.setOpaque(false); topBar.setPreferredSize(new Dimension(940, 54));
        JButton helpBtn = new JButton("Help");
        helpBtn.setFocusPainted(false); helpBtn.setFont(new Font("Segoe UI", Font.BOLD, 19));
        helpBtn.setForeground(new Color(35, 70, 120));
        helpBtn.setContentAreaFilled(false); helpBtn.setBorder(new EmptyBorder(12, 16, 11, 16));
        helpBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        helpBtn.addActionListener(e -> showHelpDialog());
        JPanel leftHelp = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0)); leftHelp.setOpaque(false); leftHelp.add(helpBtn);
        topBar.add(leftHelp, BorderLayout.WEST);

        JPanel chatStack = new JPanel(); chatStack.setOpaque(false); chatStack.setLayout(new BoxLayout(chatStack, BoxLayout.Y_AXIS));
        JButton chatBtn = new JButton();
        try {
            ImageIcon icon = new ImageIcon("resources/chatbot.png");
            Image img = icon.getImage().getScaledInstance(48, 48, Image.SCALE_SMOOTH);
            chatBtn.setIcon(new ImageIcon(img));
        } catch (Exception ex) {
            chatBtn.setText("🤖");
        }
        chatBtn.setToolTipText("Advisor Chat");
        chatBtn.setFocusPainted(false); chatBtn.setContentAreaFilled(false);
        chatBtn.setBorder(BorderFactory.createEmptyBorder(2, 2, 2, 2));
        chatBtn.addActionListener(e -> openChatDialog(this));
        chatStack.add(chatBtn);

        JPanel rightChat = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0)); rightChat.setOpaque(false); rightChat.add(chatStack);
        topBar.add(rightChat, BorderLayout.EAST);
        ogbc.gridx = 0; ogbc.gridy = 0; ogbc.insets = new Insets(8, 10, 2, 10); panel.add(topBar, ogbc);

        JPanel card = new JPanel(new GridBagLayout()) {
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                Graphics2D g2 = (Graphics2D) g;
                g2.setColor(new Color(255, 255, 255, 242));
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 18, 18);
            }
        };
        card.setOpaque(false);
        card.setPreferredSize(new Dimension(680, 540));
        card.setBorder(new CompoundBorder(new LineBorder(new Color(112, 144, 190), 2, true), new EmptyBorder(28, 36, 24, 36)));
        GridBagConstraints cgbc = new GridBagConstraints();
        cgbc.insets = new Insets(6, 6, 6, 6); cgbc.gridx = 0; cgbc.gridy = 0; cgbc.gridwidth = 2;
        JLabel title = new JLabel("CropIntel", SwingConstants.CENTER);
        title.setFont(new Font("Arial", Font.BOLD, 26));
        title.setForeground(new Color(30, 68, 120));
        card.add(title, cgbc);

        JPanel grid = new JPanel(new GridBagLayout());
        grid.setOpaque(false); GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(10, 14, 4, 14); g.anchor = GridBagConstraints.WEST; g.fill = GridBagConstraints.HORIZONTAL; g.weightx = 1;
        String[] names = { "N (Nitrogen)", "P (Phosphorus)", "K (Potassium)", "Temperature (°C)", "Humidity (%)", "pH", "Rainfall (mm)" };
        String[] iconFiles = { "n.png", "p.png", "k.png", "temperature.png", "humidity.png", "ph.png", "rainfall.png" };
        JTextField[] fields = new JTextField[names.length];
        Font labFont = new Font("Segoe UI", Font.PLAIN, 16);
        Font inFont = new Font("Segoe UI", Font.PLAIN, 16);
        for (int i = 0; i < names.length; i++) {
            int c = i % 2;
            int r = (i / 2) * 2;
            g.gridx = c; g.gridy = r;
            JLabel lab = makeIconLabel("resources/" + iconFiles[i], names[i], labFont);
            grid.add(lab, g);

            g.gridy = r + 1;
            JTextField tf = new JTextField();
            tf.setFont(inFont);
            tf.setPreferredSize(new Dimension(220, 34));
            tf.setBorder(new LineBorder(new Color(180, 200, 220), 1, true));
            tf.setMargin(new Insets(6, 11, 6, 11));
            fields[i] = tf;
            grid.add(tf, g);
        }
        int r = (6 / 2) * 2;
        JLabel soilLabel = makeIconLabel("resources/soil_type.png", "Soil Type", labFont);
        JComboBox<String> soilCombo = new JComboBox<>(new String[]{"Sandy","Loamy","Clayey","Red","Black"});
        soilCombo.setPreferredSize(new Dimension(220, 34)); g.gridx = 1; g.gridy = r; grid.add(soilLabel, g);
        g.gridy = r + 1; grid.add(soilCombo, g);

        cgbc.gridy = 1; cgbc.gridx = 0; cgbc.gridwidth = 2; cgbc.insets = new Insets(10, 0, 2, 0); card.add(grid, cgbc);

        cgbc.gridy = 2; cgbc.insets = new Insets(24, 0, 8, 0);
        JButton recommendBtn = new JButton("Recommend Crop");
        recommendBtn.setFont(new Font("Arial", Font.BOLD, 18));
        recommendBtn.setBackground(new Color(38, 186, 103));
        recommendBtn.setForeground(Color.WHITE);
        recommendBtn.setBorder(new LineBorder(new Color(30, 160, 60), 1, true));
        recommendBtn.setFocusPainted(false);
        recommendBtn.setPreferredSize(new Dimension(280, 40));
        card.add(recommendBtn, cgbc);
        ogbc.gridy = 1; ogbc.insets = new Insets(8, 10, 0, 10); panel.add(card, ogbc);

        JPanel rec = new JPanel(new BorderLayout());
        rec.setOpaque(false);
        rec.setPreferredSize(new Dimension(520, 88));
        rec.setBorder(new CompoundBorder(new LineBorder(new Color(81, 204, 61), 2, true), new EmptyBorder(10, 16, 12, 16)));
        JLabel recTitle = new JLabel("Recommendation");
        recTitle.setFont(new Font("Arial", Font.BOLD, 20)); recTitle.setForeground(new Color(81, 120, 55));
        rec.add(recTitle, BorderLayout.NORTH);
        JLabel recLabel = new JLabel("Recommended Crop: ");
        recLabel.setFont(new Font("Arial", Font.BOLD, 17)); recLabel.setForeground(new Color(49, 151, 79));
        rec.add(recLabel, BorderLayout.CENTER);
        ogbc.gridy = 2; ogbc.insets = new Insets(18, 10, 10, 10); panel.add(rec, ogbc);

        recommendBtn.addActionListener(e -> {
            String[] vals = new String[names.length];
            boolean ok = true;
            for (int i = 0; i < names.length; i++) {
                vals[i] = fields[i].getText().trim();
                if (vals[i].isEmpty()) ok = false;
                try { Double.parseDouble(vals[i]); } catch (Exception ex) { ok = false; }
            }
            if (!ok) {
                JOptionPane.showMessageDialog(this, "Enter valid numbers in all fields."); return;
            }
            String soilType = (String) soilCombo.getSelectedItem();
            recLabel.setText("Recommended Crop: [Loading...]");
            recommendBtn.setEnabled(false);

            new Thread(() -> {
                try {
                    String[] keys = { "N", "P", "K", "temperature", "humidity", "ph", "rainfall" };
                    StringBuilder sb = new StringBuilder("{");
                    for (int i = 0; i < vals.length; i++) {
                        if (i > 0) sb.append(",");
                        sb.append("\"").append(keys[i]).append("\":").append(vals[i]);
                    }
                    sb.append("}");
                    URL url = URI.create("http://localhost:5000/recommend-crop").toURL();
                    HttpURLConnection c = (HttpURLConnection) url.openConnection();
                    c.setRequestMethod("POST"); c.setDoOutput(true);
                    c.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                    c.setConnectTimeout(8000); c.setReadTimeout(15000);
                    try (OutputStream os = c.getOutputStream()) { os.write(sb.toString().getBytes("UTF-8")); }
                    int st = c.getResponseCode();
                    BufferedReader in = new BufferedReader(new InputStreamReader(
                            (st >= 200 && st < 300) ? c.getInputStream() : c.getErrorStream(), "UTF-8"));
                    String line; StringBuilder resp = new StringBuilder();
                    while ((line = in.readLine()) != null) resp.append(line); in.close();
                    String body = resp.toString(); String crop = "[Error]";
                    int k1 = body.indexOf("\"recommended_crop\"");
                    if (k1 >= 0) {
                        int c1 = body.indexOf(':', k1), q1 = body.indexOf('"', c1 + 1), q2 = body.indexOf('"', q1 + 1);
                        if (q1 >= 0 && q2 > q1) crop = body.substring(q1 + 1, q2);
                    }
                    if (!(st >= 200 && st < 300)) crop = "[Error]";
                    final String cropLine = "Recommended Crop: " + crop;
                    String fertilizer = "[Error]"; int moisture = 0;
                    if (!"[Error]".equals(crop)) {
                        double humidity = Double.parseDouble(fields[4].getText().trim());
                        double rainfall = Double.parseDouble(fields[6].getText().trim());
                        moisture = (int)Math.max(0, Math.min(100, 0.5*humidity + 0.3*Math.min(100, rainfall/2.0)));
                        String fertJson = new StringBuilder("{")
                                .append("\"Temparature\":").append(fields[3].getText().trim()).append(",")
                                .append("\"Humidity\":").append(fields[4].getText().trim()).append(",")
                                .append("\"Moisture\":").append(moisture).append(",")
                                .append("\"Soil Type\":\"").append(soilType).append("\",")
                                .append("\"Crop Type\":\"").append(crop.replace("\"","\\\"")).append("\",")
                                .append("\"Nitrogen\":").append(fields[0].getText().trim()).append(",")
                                .append("\"Potassium\":").append(fields[2].getText().trim()).append(",")
                                .append("\"Phosphorous\":").append(fields[1].getText().trim())
                                .append("}").toString();
                        URL furl = URI.create("http://localhost:5000/recommend-fertilizer").toURL();
                        HttpURLConnection fc = (HttpURLConnection) furl.openConnection();
                        fc.setRequestMethod("POST"); fc.setDoOutput(true);
                        fc.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                        fc.setConnectTimeout(8000); fc.setReadTimeout(15000);
                        try (OutputStream os = fc.getOutputStream()) { os.write(fertJson.getBytes("UTF-8")); }
                        int fst = fc.getResponseCode();
                        BufferedReader fin = new BufferedReader(new InputStreamReader(
                                (fst>=200&&fst<300)?fc.getInputStream():fc.getErrorStream(),"UTF-8"));
                        StringBuilder fresp = new StringBuilder(); String ln;
                        while ((ln = fin.readLine()) != null) fresp.append(ln);
                        fin.close();
                        String fbody = fresp.toString();
                        int f1 = fbody.indexOf("\"fertilizer\"");
                        if (f1 >= 0) {
                            int c2 = fbody.indexOf(':', f1), qA = fbody.indexOf('"', c2 + 1), qB = fbody.indexOf('"', qA + 1);
                            if (qA >= 0 && qB > qA) fertilizer = fbody.substring(qA + 1, qB);
                        }
                        if (!(fst>=200&&fst<300)) fertilizer = "[Error]";

                        saveRecommendationToDB(
                                currentUser, fields[0].getText().trim(), fields[1].getText().trim(), fields[2].getText().trim(),
                                fields[3].getText().trim(), fields[4].getText().trim(), fields[5].getText().trim(), fields[6].getText().trim(),
                                soilType, crop, fertilizer, String.valueOf(moisture)
                        );
                        final String uiDone = "<html>" + cropLine + "<br>Fertilizer: " + fertilizer + "</html>";
                        SwingUtilities.invokeLater(() -> {recLabel.setText(uiDone); recommendBtn.setEnabled(true);});
                    } else {
                        saveRecommendationToDB(
                                currentUser, fields[0].getText().trim(), fields[1].getText().trim(), fields[2].getText().trim(),
                                fields[3].getText().trim(), fields[4].getText().trim(), fields[5].getText().trim(), fields[6].getText().trim(),
                                soilType, crop, null, null
                        );
                        SwingUtilities.invokeLater(() -> {recLabel.setText(cropLine); recommendBtn.setEnabled(true);});
                    }
                } catch (Exception ex) {
                    SwingUtilities.invokeLater(() -> {
                        recLabel.setText("Recommended Crop: [Error]"); recommendBtn.setEnabled(true);
                    });
                }
            }).start();
        });

        return panel;
    }

    // ---------- Dashboard Panel ----------
    private JPanel makeDashboardPanel() {
        JPanel panel = new JPanel(new BorderLayout());
        JLabel title = new JLabel("Your Crop Recommendations");
        title.setFont(new Font("Segoe UI", Font.BOLD, 22)); 
        title.setHorizontalAlignment(SwingConstants.CENTER);
        panel.add(title, BorderLayout.NORTH);

        recTable = new JTable();
        JScrollPane scrollPane = new JScrollPane(recTable); 
        panel.add(scrollPane, BorderLayout.CENTER);
        return panel;
    }

    // ---------- Reload Dashboard Data ----------
    private void reloadDashboardData() {
        SwingWorker<Void, Void> worker = new SwingWorker<>() {
            Vector<Vector<String>> data = new Vector<>();
            Vector<String> columns = new Vector<>();
            {
                columns.add("N"); columns.add("P"); columns.add("K"); columns.add("Temperature");
                columns.add("Humidity"); columns.add("pH"); columns.add("Rainfall"); columns.add("Soil Type");
                columns.add("Crop"); columns.add("Fertilizer"); columns.add("Moisture"); columns.add("Timestamp");
            }

            @Override
            protected Void doInBackground() {
                String query = "SELECT n,p,k,temperature,humidity,ph,rainfall,soil_type,crop,fertilizer,moisture,timestamp FROM recommendations WHERE username = ?";
                try (Connection con = DriverManager.getConnection(
                        databaseUrl(), databaseUser(), databasePassword());
                     PreparedStatement ps = con.prepareStatement(query)) {
                    ps.setString(1, currentUser);
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            Vector<String> row = new Vector<>();
                            row.add(rs.getString("n")); row.add(rs.getString("p")); row.add(rs.getString("k"));
                            row.add(rs.getString("temperature")); row.add(rs.getString("humidity"));
                            row.add(rs.getString("ph")); row.add(rs.getString("rainfall")); row.add(rs.getString("soil_type"));
                            row.add(rs.getString("crop")); row.add(rs.getString("fertilizer")); row.add(rs.getString("moisture"));
                            row.add(rs.getString("timestamp"));
                            data.add(row);
                        }
                    }
                } catch (SQLException e) {
                    JOptionPane.showMessageDialog(SmartCropAdvisory.this, "Error loading data: " + e.getMessage());
                }
                return null;
            }
            @Override
            protected void done() {
                DefaultTableModel model = new DefaultTableModel(data, columns);
                recTable.setModel(model);
            }
        };
        worker.execute();
    }

    // ---------- Save To Database ----------
    private void saveRecommendationToDB(String username, String n, String p, String k, String temp, String hum, String ph, String rain,
                                        String soilType, String crop, String fertilizer, String moisture) {
        String sql = "INSERT INTO recommendations (username, n, p, k, temperature, humidity, ph, rainfall, soil_type, crop, fertilizer, moisture) VALUES (?,?,?,?,?,?,?,?,?,?,?,?)";
        try (Connection con = DriverManager.getConnection(
                databaseUrl(), databaseUser(), databasePassword());
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, username); ps.setBigDecimal(2, new java.math.BigDecimal(n));
            ps.setBigDecimal(3, new java.math.BigDecimal(p)); ps.setBigDecimal(4, new java.math.BigDecimal(k));
            ps.setBigDecimal(5, new java.math.BigDecimal(temp)); ps.setBigDecimal(6, new java.math.BigDecimal(hum));
            ps.setBigDecimal(7, new java.math.BigDecimal(ph)); ps.setBigDecimal(8, new java.math.BigDecimal(rain));
            ps.setString(9, soilType); ps.setString(10, crop);
            if (fertilizer == null) ps.setNull(11, java.sql.Types.VARCHAR); else ps.setString(11, fertilizer);
            if (moisture == null) ps.setNull(12, java.sql.Types.DECIMAL); else ps.setBigDecimal(12, new java.math.BigDecimal(moisture));
            ps.executeUpdate();
        } catch (SQLException ex) { System.err.println("DB insert error: " + ex.getMessage()); }
    }

    // ---------- CROP REQUIREMENTS PANEL (NEW & FIXED) ----------
    private JPanel makeCropRequirementsPanel() {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setBackground(new Color(241, 244, 252));
        GridBagConstraints ogbc = new GridBagConstraints();

        JPanel topBar = new JPanel(new BorderLayout());
        topBar.setOpaque(false); topBar.setPreferredSize(new Dimension(940, 54));
        JLabel sectionHead = new JLabel("Check Crop Requirements", SwingConstants.CENTER);
        sectionHead.setFont(new Font("Arial", Font.BOLD, 22));
        sectionHead.setForeground(new Color(30, 68, 120));
        topBar.add(sectionHead, BorderLayout.CENTER);
        ogbc.gridx = 0; ogbc.gridy = 0; ogbc.insets = new Insets(8, 10, 2, 10);
        panel.add(topBar, ogbc);

        JPanel inputCard = new JPanel(new GridBagLayout());
        inputCard.setOpaque(false);
        inputCard.setPreferredSize(new Dimension(680, 70));
        inputCard.setBorder(new CompoundBorder(
            new LineBorder(new Color(112, 144, 190), 2, true), new EmptyBorder(18, 36, 8, 36)
        ));

        GridBagConstraints cgbc = new GridBagConstraints();
        cgbc.insets = new Insets(4, 8, 4, 8);

        JLabel cropLab = makeIconLabel("resources/crop.png", "Crop Name", new Font("Segoe UI", Font.PLAIN, 18));
        cgbc.gridx = 0; cgbc.gridy = 0; cgbc.anchor = GridBagConstraints.EAST;
        inputCard.add(cropLab, cgbc);

        JTextField cropField = new JTextField(50);
        cropField.setFont(new Font("Segoe UI", Font.PLAIN, 18));
        cropField.setPreferredSize(new Dimension(360, 38));
        cropField.setMinimumSize(new Dimension(300, 38));
        cropField.setBorder(new LineBorder(new Color(180, 200, 220), 1, true));
        cropField.setMargin(new Insets(8, 13, 8, 13));
        cgbc.gridx = 1; cgbc.weightx = 1; cgbc.fill = GridBagConstraints.HORIZONTAL; cgbc.anchor = GridBagConstraints.CENTER;
        inputCard.add(cropField, cgbc);

        
        JButton recommendBtn = new JButton("Recommend");
        recommendBtn.setFont(new Font("Arial", Font.BOLD, 18));
        recommendBtn.setBackground(new Color(38, 186, 103));
        recommendBtn.setForeground(Color.WHITE);
        recommendBtn.setBorder(new LineBorder(new Color(30, 160, 60), 1, true));
        recommendBtn.setFocusPainted(false);
        recommendBtn.setPreferredSize(new Dimension(170, 38));
        cgbc.gridx = 2; cgbc.weightx = 0; cgbc.fill = GridBagConstraints.NONE; cgbc.anchor = GridBagConstraints.WEST;
        inputCard.add(recommendBtn, cgbc);

        ogbc.gridy = 1; ogbc.gridx = 0; ogbc.insets = new Insets(10, 10, 0, 10);
        panel.add(inputCard, ogbc);

        JPanel rec = new JPanel(new BorderLayout());
        rec.setOpaque(false);
        rec.setPreferredSize(new Dimension(800, 270));
        rec.setBorder(new CompoundBorder(
            new LineBorder(new Color(81, 204, 61), 2, true), new EmptyBorder(13, 28, 13, 28)
        ));
        JLabel recTitle = new JLabel("Recommended Ranges");
        recTitle.setFont(new Font("Arial", Font.BOLD, 20));
        recTitle.setForeground(new Color(81, 120, 55));
        rec.add(recTitle, BorderLayout.NORTH);

        JPanel cols = new JPanel(new GridLayout(1, 2, 34, 0));
        JPanel leftCol = new JPanel();
        leftCol.setOpaque(false);
        leftCol.setLayout(new BoxLayout(leftCol, BoxLayout.Y_AXIS));
        JPanel rightCol = new JPanel();
        rightCol.setOpaque(false);
        rightCol.setLayout(new BoxLayout(rightCol, BoxLayout.Y_AXIS));

        JLabel[] outputs = new JLabel[8];
        String[] labs = {"N", "P", "K", "Temp (deg C)", "Humidity (%)", "pH", "Rainfall (mm)", "Soil"};
        for (int i = 0; i < 8; i++) {
            outputs[i] = new JLabel();
            outputs[i].setFont(new Font("Arial", Font.BOLD, 18));
            outputs[i].setForeground(new Color(35, 150, 60));
            outputs[i].setText("");
            if (i < 4) leftCol.add(outputs[i]);
            else rightCol.add(outputs[i]);
        }
        cols.add(leftCol); cols.add(rightCol);
        rec.add(cols, BorderLayout.CENTER);

        ogbc.gridy = 2; ogbc.insets = new Insets(10, 14, 18, 14); panel.add(rec, ogbc);

        recommendBtn.addActionListener(e -> {
            String cropInput = cropField.getText().trim();
            for (JLabel out : outputs) out.setText("");
            if (cropInput.isEmpty()) {
                outputs[0].setText("Please enter a crop name.");
                return;
            }
            recommendBtn.setEnabled(false);
            outputs[0].setText("Loading...");
            new Thread(() -> {
                try {
                    String payload = String.format("{\"crop_name\":\"%s\"}", cropInput.replace("\"", "\\\""));
                    URL url = URI.create("http://localhost:5000/crop-requirements").toURL();
                    HttpURLConnection c = (HttpURLConnection) url.openConnection();
                    c.setRequestMethod("POST");
                    c.setDoOutput(true);
                    c.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                    try (OutputStream os = c.getOutputStream()) { os.write(payload.getBytes("UTF-8")); }
                    int st = c.getResponseCode();
                    BufferedReader in = new BufferedReader(new InputStreamReader(
                            (st >= 200 && st < 300) ? c.getInputStream() : c.getErrorStream(), "UTF-8"));
                    StringBuilder resp = new StringBuilder(); String line;
                    while ((line = in.readLine()) != null) resp.append(line);
                    in.close();
                    String body = resp.toString();
                    if (!(st >= 200 && st < 300)) {
                        outputs[0].setText("<html><b>Error:</b> Could not find crop or contact server.</html>");
                        recommendBtn.setEnabled(true);
                        return;
                    }
                    String[] keys = {
                        "\"N_range\"", "\"P_range\"", "\"K_range\"", "\"Temperature_range\"",
                        "\"Humidity_range\"", "\"pH_range\"", "\"Rainfall_range\"", "\"Soil_Type\""
                    };
                    String[] vals = new String[8];
                    for (int i = 0; i < keys.length; i++) {
                        int idx = body.indexOf(keys[i]);
                        vals[i] = "";
                        if (idx >= 0) {
                            int c1 = body.indexOf(':', idx), q1 = body.indexOf('\"', c1 + 1), q2 = body.indexOf('\"', q1 + 1);
                            if (q1 >= 0 && q2 > q1)
                                vals[i] = body.substring(q1 + 1, q2);
                        }
                    }
                    vals[3] = vals[3].replace("°C", " deg C").replace("\\u00b0C", " deg C");

                    SwingUtilities.invokeLater(() -> {
                        for (int i = 0; i < 8; i++) {
                            outputs[i].setText("<html><b>" + labs[i] + ":</b> " + vals[i] + "</html>");
                        }
                        recommendBtn.setEnabled(true);
                    });
                } catch (Exception ex) {
                    SwingUtilities.invokeLater(() -> {
                        outputs[0].setText("<html><b>Error:</b> Could not reach server.</html>");
                        recommendBtn.setEnabled(true);
                    });
                }
            }).start();
        });

        return panel;
    }

    // ---------- Helper Dialogs ----------
    private void showHelpDialog() {
        String msg = "How to use:\n" +
                "1) Enter N, P, K, Temperature (°C), Humidity (%), pH, Rainfall (mm).\n" +
                "2) Select Soil Type.\n" +
                "3) Click \"Recommend Crop\" to get the suggested crop and fertilizer.\n" +
                "4) See the result in the Recommendation box.\n" +
                "5) Use Dashboard tab to see your complete history.";
        JOptionPane.showMessageDialog(this, msg, "How to Use", JOptionPane.INFORMATION_MESSAGE);
    }

    private void openChatDialog(Frame owner) {
        JDialog dlg = new JDialog(owner, "Advisor Chat", true);
        dlg.setSize(680, 460); dlg.setLocationRelativeTo(owner);
        JPanel chatPanel = new JPanel(new BorderLayout(10,10));
        chatPanel.setBorder(new EmptyBorder(12,12,12,12));
        JTextArea chatArea = new JTextArea(18, 60);
        chatArea.setEditable(false); chatArea.setLineWrap(true); chatArea.setWrapStyleWord(true);
        JScrollPane scroll = new JScrollPane(chatArea);
        final JTextField input = new JTextField(); final JButton send = new JButton("Send"); send.setPreferredSize(new Dimension(90, 34));
        JPanel bar = new JPanel(new BorderLayout(8,8)); bar.add(input, BorderLayout.CENTER); bar.add(send, BorderLayout.EAST);
        chatPanel.add(scroll, BorderLayout.CENTER); chatPanel.add(bar, BorderLayout.SOUTH); dlg.setContentPane(chatPanel);

        ActionListener act = ev -> {
            String msg = input.getText().trim(); if (msg.isEmpty()) return;
            chatArea.append("You: " + msg + "\n"); input.setText(""); send.setEnabled(false);
            new Thread(() -> {
                try {
                    String payload = "{\"message\":\"" + msg.replace("\\", "\\\\").replace("\"", "\\\"") + "\"}";
                    URL url = URI.create("http://localhost:5000/chat").toURL();
                    HttpURLConnection c = (HttpURLConnection) url.openConnection();
                    c.setRequestMethod("POST"); c.setDoOutput(true);
                    c.setRequestProperty("Content-Type","application/json; charset=UTF-8");
                    try(OutputStream os=c.getOutputStream()){ os.write(payload.getBytes("UTF-8")); }
                    BufferedReader in=new BufferedReader(new InputStreamReader(c.getInputStream(),"UTF-8"));
                    String line; StringBuilder resp=new StringBuilder();
                    while((line=in.readLine())!=null) resp.append(line); in.close();
                    String json=resp.toString(); String reply = "[No reply]"; int k = json.indexOf("\"reply\"");
                    if(k>=0){
                        int c1=json.indexOf(':',k), q1=json.indexOf('\"',c1+1), q2=-1; boolean esc=false;
                        for(int i=q1+1;i<json.length();i++){
                            char ch=json.charAt(i); if(ch=='\\'){esc=!esc;continue;} if(ch=='\"'&&!esc){q2=i;break;} esc=false;
                        }
                        if(q1>=0&&q2>q1) reply=json.substring(q1+1,q2);
                    }
                    String out = reply.replace("\\n", "\n").replace("\\t", "    ").replace("```", "");
                    SwingUtilities.invokeLater(() -> { chatArea.append("Bot: " + out + "\n"); send.setEnabled(true); });
                } catch(Exception ex) {
                    SwingUtilities.invokeLater(() -> { chatArea.append("Bot: [Error]\n"); send.setEnabled(true); });
                }
            }).start();
        };
        send.addActionListener(act); input.addActionListener(act); dlg.setVisible(true);
    }

    // ---------- MAIN ----------
    public static void main(String[] args) {
        try { UIManager.setLookAndFeel(UIManager.getCrossPlatformLookAndFeelClassName()); } catch (Exception ignore) {}
        SwingUtilities.invokeLater(() -> {
            LoginDialog ld = new LoginDialog(null);
            ld.setVisible(true);
            if (ld.accepted()) {
                SmartCropAdvisory frame = new SmartCropAdvisory(ld.userField.getText().trim());
                frame.setVisible(true);
            } else System.exit(0);
        });
    }
}









