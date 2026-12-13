package com.victrix.plugins;

import com.intellij.ide.DataManager;
import com.intellij.ide.RecentProjectsManager;
import com.intellij.openapi.Disposable;
import com.intellij.openapi.actionSystem.DataProvider;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.wm.impl.welcomeScreen.recentProjects.*;
import kotlin.jvm.functions.Function0;

import javax.swing.*;
import javax.swing.tree.DefaultMutableTreeNode;
import java.awt.*;
import java.awt.event.AWTEventListener;
import java.awt.event.ContainerEvent;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.util.*;
import java.util.List;

/** Compatibility adapter for IntelliJ 263's welcome-screen collectors. */
public final class RemoteGroupsService implements Disposable {
    private boolean installed;
    private final RemoteProjectGroups groups;
    private final Map<JTree, WeakReference<DataProvider>> providers = new WeakHashMap<>();
    private final Map<RootItem, List<Function0<List<RecentProjectTreeItem>>>> originalCollectors =
            new WeakHashMap<>();
    private Field collectorsField;
    private final AWTEventListener componentListener = event -> {
        if (event instanceof ContainerEvent added && added.getID() == ContainerEvent.COMPONENT_ADDED) {
            Component child = added.getChild();
            SwingUtilities.invokeLater(() -> {
                if (installed && attachToTrees(child)) refresh();
            });
        }
    };

    public RemoteGroupsService() {
        this(new RemoteProjectGroups());
    }

    RemoteGroupsService(RemoteProjectGroups groups) {
        this.groups = groups;
    }

    public void install() {
        if (installed) return;
        try {
            collectorsField = findCollectorsField();
        } catch (ReflectiveOperationException | RuntimeException exception) {
            Logger.getInstance(getClass()).warn("RemoteGroups: unsupported welcome-screen collector", exception);
            return;
        }
        installed = true;
        Toolkit.getDefaultToolkit().addAWTEventListener(componentListener, AWTEvent.CONTAINER_EVENT_MASK);
        boolean attached = false;
        for (Window window : Window.getWindows()) attached |= attachToTrees(window);
        if (attached) refresh();
    }

    private boolean attachToTrees(Component component) {
        boolean attached = false;
        if (component instanceof JTree tree
                && tree.getModel().getRoot() instanceof DefaultMutableTreeNode node
                && node.getUserObject() instanceof RootItem root
                && attachToRoot(root)) {
            protectActions(tree);
            attached = true;
        }
        if (component instanceof Container container) {
            for (Component child : container.getComponents()) attached |= attachToTrees(child);
        }
        return attached;
    }

    // Home supplies its own project-aware collector. Wrap that instance so it keeps
    // excluding the current project and remains in IntelliJ's normal refresh path.
    @SuppressWarnings("unchecked")
    boolean attachToRoot(RootItem root) {
        if (originalCollectors.containsKey(root)) return false;
        try {
            Field field = collectorsField == null ? findCollectorsField() : collectorsField;
            List<Function0<List<RecentProjectTreeItem>>> originals =
                    (List<Function0<List<RecentProjectTreeItem>>>) field.get(root);
            int cloneIndex = originals.indexOf(ProjectCollectors.cloneableProjectsCollector);
            if (originals.size() != 2 || cloneIndex < 0) return false;
            int recentIndex = 1 - cloneIndex;
            Function0<List<RecentProjectTreeItem>> recent = originals.get(recentIndex);
            List<Function0<List<RecentProjectTreeItem>>> wrapped = new ArrayList<>(originals);
            wrapped.set(recentIndex, () -> groups.collect(recent.invoke()));
            field.set(root, wrapped);
            originalCollectors.put(root, originals);
            root.invalidate();
            return true;
        } catch (ReflectiveOperationException exception) {
            Logger.getInstance(getClass()).warn("RemoteGroups: cannot attach to Projects and Files", exception);
            return false;
        }
    }

    private static Field findCollectorsField() throws NoSuchFieldException {
        Field field = RootItem.class.getDeclaredField("collectors");
        field.setAccessible(true);
        return field;
    }

    @SuppressWarnings("unchecked")
    void protectActions(Component component) {
        if (component instanceof JTree tree
                && tree.getModel().getRoot() instanceof DefaultMutableTreeNode root
                && root.getUserObject() instanceof RootItem
                && !providers.containsKey(tree)) {
            DataProvider original = DataManager.getDataProvider(tree);
            if (original != null) {
                providers.put(tree, new WeakReference<>(original));
                DataManager.removeDataProvider(tree);
                DataManager.registerDataProvider(tree, dataId -> {
                    Object value = original.getData(dataId);
                    if ("RECENT_PROJECT_SELECTED_ITEMS".equals(dataId) && value instanceof List<?>) {
                        return groups.actionSelection((List<RecentProjectTreeItem>) value);
                    }
                    if ("RECENT_PROJECT_SELECTED_ITEM".equals(dataId)
                            && value instanceof ProjectsGroupItem group && groups.owns(group)) return null;
                    return value;
                });
            }
        }
    }

    private static void refresh() {
        ApplicationManager.getApplication().getMessageBus()
                .syncPublisher(RecentProjectsManager.Companion.getRECENT_PROJECTS_CHANGE_TOPIC()).change();
    }

    @Override
    public void dispose() {
        if (!installed) return;
        installed = false;
        Toolkit.getDefaultToolkit().removeAWTEventListener(componentListener);
        originalCollectors.forEach((root, originals) -> {
            try {
                collectorsField.set(root, originals);
                root.invalidate();
            } catch (IllegalAccessException exception) {
                Logger.getInstance(getClass()).warn("RemoteGroups: cannot restore Projects and Files", exception);
            }
        });
        originalCollectors.clear();
        providers.forEach((tree, reference) -> {
            DataProvider original = reference.get();
            if (original != null) {
                DataManager.removeDataProvider(tree);
                DataManager.registerDataProvider(tree, original);
            }
        });
        providers.clear();
        if (!ApplicationManager.getApplication().isDisposed()) refresh();
    }
}
