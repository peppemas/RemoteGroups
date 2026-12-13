package com.victrix.plugins;

import com.intellij.ide.AppLifecycleListener;
import com.intellij.openapi.application.ApplicationManager;

import javax.swing.SwingUtilities;

public final class RemoteGroupsStartup implements AppLifecycleListener {
    @Override
    public void appStarted() {
        SwingUtilities.invokeLater(() ->
                ApplicationManager.getApplication().getService(RemoteGroupsService.class).install());
    }
}
