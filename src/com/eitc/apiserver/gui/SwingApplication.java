package com.eitc.apiserver.gui;

import java.awt.GraphicsEnvironment;

import javax.swing.SwingUtilities;
import javax.swing.UIManager;

/**
 * Swing GUI entry point for the API Server.
 */
public final class SwingApplication {

    private SwingApplication() {
        // Application entry point; do not instantiate.
    }

    public static void main(String[] args) {
        if (GraphicsEnvironment.isHeadless()) {
            System.err.println("The Swing application requires a desktop environment");
            return;
        }

        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception exception) {
            System.err.println("Unable to use the system look and feel: "
                    + exception.getMessage());
        }

        SwingUtilities.invokeLater(() -> {
            ServerFrame frame = new ServerFrame();
            frame.setVisible(true);
        });
    }
}
