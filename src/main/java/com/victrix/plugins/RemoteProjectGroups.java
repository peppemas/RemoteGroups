package com.victrix.plugins;

import com.intellij.ide.ProjectGroup;
import com.intellij.openapi.wm.impl.welcomeScreen.recentProjects.*;

import java.net.URI;
import java.util.*;

/** Presentation only: never adds remote paths to RecentProjectsManager's local groups. */
public final class RemoteProjectGroups {
    private final Map<String, ProjectGroup> groups = new HashMap<>();

    public List<RecentProjectTreeItem> collect(List<RecentProjectTreeItem> projects) {
        Map<String, List<RecentProjectTreeItem>> members = new LinkedHashMap<>();
        Map<RecentProjectTreeItem, String> hosts = new IdentityHashMap<>();
        for (RecentProjectTreeItem item : projects) {
            String host = machine(item);
            if (host != null) {
                hosts.put(item, host);
                members.computeIfAbsent(host, ignored -> new ArrayList<>()).add(item);
            }
        }
        List<RecentProjectTreeItem> result = new ArrayList<>();
        Set<String> emitted = new HashSet<>();
        for (RecentProjectTreeItem item : projects) {
            String host = hosts.get(item);
            if (host == null) result.add(item);
            else if (emitted.add(host)) {
                ProjectGroup group = groups.computeIfAbsent(host, name -> {
                    ProjectGroup created = new ProjectGroup(name);
                    created.setExpanded(true);
                    return created;
                });
                result.add(groupItem(group, members.get(host)));
            }
        }
        groups.keySet().retainAll(members.keySet());
        return result;
    }

    static String machine(RecentProjectTreeItem item) {
        if (item instanceof ProviderRecentProjectItem remote) {
            // Both the daemon and Station expose the environment/machine label here.
            String environment = remote.getProviderPath();
            if (environment != null && !environment.isBlank()) return environment.strip();
            return machineFromPath(remote.getProjectPath());
        }
        if (item instanceof RecentProjectItem local) return machineFromPath(local.projectPath);
        return null;
    }

    static String machineFromPath(String path) {
        if (path == null) return null;
        String normalized = path.replace('\\', '/');
        if (normalized.regionMatches(true, 0, "//wsl$/", 0, 7)
                || normalized.regionMatches(true, 0, "//wsl.localhost/", 0, 16)) {
            int start = normalized.indexOf('/', 2) + 1;
            int end = normalized.indexOf('/', start);
            String distribution = end < 0 ? normalized.substring(start) : normalized.substring(start, end);
            return distribution.isBlank() ? null : "WSL: " + distribution;
        }
        try {
            URI uri = URI.create(normalized);
            if (!Set.of("ssh", "sftp", "remote-dev").contains(
                    Objects.toString(uri.getScheme(), "").toLowerCase(Locale.ROOT))) return null;
            String host = uri.getHost();
            return host == null ? null : host.toLowerCase(Locale.ROOT);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    /* The platform's group type predates provider projects. Its tree API accepts TreeItem
       children, but its constructor still declares local items. Keep this bridge isolated;
       RemoteGroupsCustomization expands synthetic group selections into their original
       leaves before platform actions run (those actions assume local group children). */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static ProjectsGroupItem groupItem(ProjectGroup group, List<RecentProjectTreeItem> children) {
        return new ProjectsGroupItem(group, (List) List.copyOf(children));
    }

    public boolean owns(ProjectsGroupItem item) {
        return groups.values().stream().anyMatch(group -> group == item.getGroup());
    }

    public List<RecentProjectTreeItem> actionSelection(List<RecentProjectTreeItem> selection) {
        List<RecentProjectTreeItem> result = new ArrayList<>();
        for (RecentProjectTreeItem item : selection) {
            if (item instanceof ProjectsGroupItem group && owns(group)) result.addAll(group.children());
            else result.add(item);
        }
        return result.stream().distinct().toList();
    }
}
