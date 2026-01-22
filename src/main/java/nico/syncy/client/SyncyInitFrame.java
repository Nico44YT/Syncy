package nico.syncy.client;

import nico.syncy.SyncyConfig;
import nico.syncy.SyncyPreLaunch;

import javax.swing.*;
import java.awt.*;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

public class SyncyInitFrame extends JPanel {

    private final JTextField distributorField;
    private final JButton saveButton;
    private final JButton cancelButton;

    public SyncyInitFrame(JDialog dialog) {
        this.distributorField = new JTextField(30);
        this.saveButton = new JButton("Save");
        this.cancelButton = new JButton("Cancel");

        setLayout(new BorderLayout(10, 10));
        setBorder(BorderFactory.createEmptyBorder(15, 15, 15, 15));

        // Input panel
        JPanel inputPanel = new JPanel(new BorderLayout(5, 5));
        inputPanel.add(new JLabel("Distributor URL:"), BorderLayout.NORTH);
        inputPanel.add(distributorField, BorderLayout.CENTER);

        // Button panel
        JPanel buttonPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        buttonPanel.add(cancelButton);
        buttonPanel.add(saveButton);

        add(inputPanel, BorderLayout.CENTER);
        add(buttonPanel, BorderLayout.SOUTH);

        saveButton.addActionListener(e -> {
            String rawUrl = distributorField.getText().trim();

            if (rawUrl.isEmpty()) {
                showError("Distributor URL cannot be empty.");
                return;
            }

            // Ensure scheme exists
            String url = rawUrl;
            if (!rawUrl.startsWith("http://") && !rawUrl.startsWith("https://")) {
                url = "http://" + rawUrl;
            }

            try {
                if (!tryPingingServer(url)) {
                    showError("Could not reach distributor at:\n" + url);
                    return;
                }

                SyncyConfig config = new SyncyConfig(url, false, -1);
                SyncyPreLaunch.writeConfig(SyncyPreLaunch.getConfig(), config);

                dialog.dispose();

            } catch (Exception ex) {
                showError("Failed to save config:\n" + ex.getMessage());
            }
        });

        cancelButton.addActionListener(e -> {
            dialog.dispose();
        });
    }

    private boolean tryPingingServer(String url) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .GET()
                .build();

        HttpResponse<String> response = SyncyPreLaunch.httpClient.send(
                request,
                HttpResponse.BodyHandlers.ofString()
        );

        return response.statusCode() == 200;
    }

    private void showError(String message) {
        JOptionPane.showMessageDialog(
                this,
                message,
                "Validation Error",
                JOptionPane.ERROR_MESSAGE
        );
    }
}