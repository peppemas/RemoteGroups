package com.victrix.plugins;

import com.intellij.ide.ProjectGroup;
import com.intellij.ide.DataManager;
import com.intellij.ide.RecentProject;
import com.intellij.ide.RecentProjectStatus;
import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.wm.impl.welcomeScreen.recentProjects.*;
import org.junit.Test;

import javax.swing.Icon;
import javax.swing.JTree;
import javax.swing.SwingUtilities;
import javax.swing.tree.DefaultMutableTreeNode;
import java.util.List;

import static org.junit.Assert.*;

public class RemoteProjectGroupsTest {
    @Test
    public void wrapsTheHomePanelsOwnCollectorAndRegroupsOnRefresh() throws Exception {
        var first = remote("one", "user@server", "/one");
        var second = remote("two", "user@server", "/two");
        var current = new java.util.concurrent.atomic.AtomicReference<List<RecentProjectTreeItem>>(List.of(first));
        // Home constructs a separate list and supplies a project-aware collector.
        var root = new RootItem(List.of(ProjectCollectors.cloneableProjectsCollector, current::get));
        var service = new RemoteGroupsService();
        assertTrue(service.attachToRoot(root));
        assertFalse(service.attachToRoot(root));
        var field = RootItem.class.getDeclaredField("collectors");
        field.setAccessible(true);
        var collectors = (List<?>) field.get(root);
        assertSame(ProjectCollectors.cloneableProjectsCollector, collectors.getFirst());
        var recent = (kotlin.jvm.functions.Function0<?>) collectors.get(1);
        assertEquals(List.of(first), ((RecentProjectTreeItem) ((List<?>) recent.invoke()).getFirst()).children());
        current.set(List.of(first, second));
        assertEquals(List.of(first, second),
                ((RecentProjectTreeItem) ((List<?>) recent.invoke()).getFirst()).children());
    }

    @Test
    @SuppressWarnings("removal")
    public void treeDataProviderExpandsSyntheticGroupsAndPreservesOtherData() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            RemoteProjectGroups grouping = new RemoteProjectGroups();
            var first = remote("one", "server", "/one");
            var group = grouping.collect(List.of(first)).getFirst();
            var tree = new JTree(new DefaultMutableTreeNode(new RootItem(List.of())));
            DataManager.registerDataProvider(tree, id -> switch (id) {
                case "RECENT_PROJECT_SELECTED_ITEMS" -> List.of(group);
                case "RECENT_PROJECT_SELECTED_ITEM" -> group;
                case "OTHER" -> "preserved";
                default -> null;
            });
            var service = new RemoteGroupsService(grouping);
            service.protectActions(tree);
            service.protectActions(tree); // Repeated component events must not stack wrappers.
            var data = DataManager.getDataProvider(tree);
            assertEquals(List.of(first), data.getData("RECENT_PROJECT_SELECTED_ITEMS"));
            assertNull(data.getData("RECENT_PROJECT_SELECTED_ITEM"));
            assertEquals("preserved", data.getData("OTHER"));
        });
    }

    @Test
    public void groupsInterleavedMachinesAndPreservesLocalGroupsAndOrder() {
        RemoteProjectGroups grouping = new RemoteProjectGroups();
        var local = local("C:/projects/local");
        var manual = new ProjectsGroupItem(new ProjectGroup("Work"), List.of(local("C:/work")));
        var first = remote("one", "server-a", "/home/a");
        var second = remote("two", "server-b", "/home/b");
        var third = remote("three", "server-a", "/home/c");
        var result = grouping.collect(List.of(local, first, second, manual, third));
        assertEquals(4, result.size());
        assertSame(local, result.get(0));
        assertEquals("server-a", result.get(1).displayName());
        assertEquals(List.of(first, third), result.get(1).children());
        assertEquals(List.of(second), result.get(2).children());
        assertSame(manual, result.get(3));
    }

    @Test
    public void preservesCollapseAndUpdatesMembershipWithoutDuplicates() {
        RemoteProjectGroups grouping = new RemoteProjectGroups();
        var first = remote("one", "server", "/one");
        var group = (ProjectsGroupItem) grouping.collect(List.of(first)).getFirst();
        assertTrue(group.getGroup().isExpanded());
        group.getGroup().setExpanded(false);
        var second = remote("two", "server", "/two");
        var updated = (ProjectsGroupItem) grouping.collect(List.of(second)).getFirst();
        assertSame(group.getGroup(), updated.getGroup());
        assertFalse(updated.getGroup().isExpanded());
        assertEquals(List.of(second), updated.children());
        assertTrue(grouping.collect(List.of()).isEmpty());
    }

    @Test
    public void selectedMachineBecomesOriginalLeavesForPlatformActions() {
        RemoteProjectGroups grouping = new RemoteProjectGroups();
        var first = remote("one", "server", "/one");
        var second = remote("two", "server", "/two");
        var group = grouping.collect(List.of(first, second)).getFirst();
        assertEquals(List.of(first, second), grouping.actionSelection(List.of(group, first)));
        // Never feed synthetic provider children into IntelliJ's local-only group actions.
        assertTrue(grouping.actionSelection(List.of(group)).stream()
                .allMatch(ProviderRecentProjectItem.class::isInstance));
        var manual = new ProjectsGroupItem(new ProjectGroup("Manual"), List.of(local("C:/work")));
        assertSame(manual, grouping.actionSelection(List.of(manual)).getFirst());
    }

    @Test
    public void retainsProviderObjectsAndRemoveDelegation() {
        var project = new StubProject("one", "server", "/one");
        var original = new ProviderRecentProjectItem("provider:one", project);
        var leaf = (ProviderRecentProjectItem) new RemoteProjectGroups()
                .collect(List.of(original)).getFirst().children().getFirst();
        assertSame(original, leaf);
        assertTrue(leaf.canOpenProject());
        leaf.removeFromRecent();
        assertTrue(project.removed);
    }

    @Test
    public void recognizesWslAndSshAndLeavesUnknownPathsAlone() {
        assertEquals("WSL: Ubuntu", RemoteProjectGroups.machineFromPath("\\\\wsl.localhost\\Ubuntu\\home\\me"));
        assertEquals("WSL: Debian", RemoteProjectGroups.machineFromPath("//wsl$/Debian/home/me"));
        assertEquals("server", RemoteProjectGroups.machineFromPath("ssh://root@SERVER:2222/home/a"));
        assertNull(RemoteProjectGroups.machineFromPath("C:/projects/local"));
        assertNull(RemoteProjectGroups.machineFromPath("/home/local"));
        assertNull(RemoteProjectGroups.machineFromPath("https://example.com/repo"));
        assertNull(RemoteProjectGroups.machineFromPath("ssh://[invalid"));
        assertNull(RemoteProjectGroups.machine(remote("unknown", "", "/unknown")));
    }

    @Test
    public void groupsWslLocalPathsAndPreservesUnknownProviderItems() {
        var unknown = remote("unknown", null, "/unknown");
        var wsl = local("//wsl$/Ubuntu/home/project");
        var result = new RemoteProjectGroups().collect(List.of(unknown, wsl));
        assertSame(unknown, result.getFirst());
        assertEquals("WSL: Ubuntu", result.get(1).displayName());
        assertSame(wsl, result.get(1).children().getFirst());
    }

    private static RecentProjectItem local(String path) {
        return new RecentProjectItem(path, "local", "local", null, false, null, 0L);
    }

    private static ProviderRecentProjectItem remote(String id, String machine, String path) {
        return new ProviderRecentProjectItem("provider:" + id, new StubProject(id, machine, path));
    }

    private static final class StubProject implements RecentProject {
        private final String id, machine, path;
        boolean opened, removed;

        StubProject(String id, String machine, String path) {
            this.id = id;
            this.machine = machine;
            this.path = path;
        }

        public String getDisplayName() { return id; }
        public String getProjectPath() { return path; }
        public String getBranchName() { return null; }
        public String getProviderName() { return "Remote"; }
        public String getProviderPath() { return machine; }
        public String getProjectId() { return id; }
        public Long getActivationTimestamp() { return 0L; }
        public Icon getIcon() { return null; }
        public Icon getProviderIcon() { return null; }
        public RecentProjectStatus getStatus() { return null; }
        public List<AnAction> getAdditionalActions() { return List.of(); }
        public boolean canOpenProject() { return true; }
        public void openProject(AnActionEvent event) { opened = true; }
        public void removeFromRecent() { removed = true; }
    }
}
