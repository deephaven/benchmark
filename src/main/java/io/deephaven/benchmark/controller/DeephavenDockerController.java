/* Copyright (c) 2022-2026 Deephaven Data Labs and Patent Pending */
package io.deephaven.benchmark.controller;

import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import io.deephaven.benchmark.util.Exec;
import io.deephaven.benchmark.util.Strings;
import io.deephaven.benchmark.util.Threads;

/**
 * A <code>Controller</code> implementation that handes docker start, stop and logging through
 * <code>docker compose</code> calls. This implementation does not handle remote docker calls and requires that the
 * service be on the same system as the controller.
 */
public class DeephavenDockerController implements Controller {
    final String composePropPath;
    final String httpHostPort;
    final long stopTimeoutSecs;
    final Path workDir;

    /**
     * Make a Deephaven <code>Controller</code> instance for starting/stopping a local instance of Deephaven.
     * 
     * @param composePath the path to the <code>docker-compose.yml</code> file or null
     * @param httpHostPort HTTP host and port for checking availability or null (ex deephaven.addr=localhost:10000)
     * @param stopTimeoutSecs max seconds docker waits for a clean shutdown before SIGKILL; 0 kills immediately and
     *        discards on-exit artifacts like JFR dumps
     */
    public DeephavenDockerController(String composePath, String httpHostPort, long stopTimeoutSecs) {
        this.composePropPath = (composePath == null) ? "" : composePath.trim();
        this.httpHostPort = (httpHostPort == null) ? "" : httpHostPort.trim();
        this.stopTimeoutSecs = Math.max(0, stopTimeoutSecs);
        this.workDir = composePropPath.isBlank() ? Paths.get(".") : Paths.get(composePropPath).getParent();
    }

    /**
     * Start the services that match the given prefixes. If an existing Deephaven service is running, stop all services
     * first. If a docker compose file is not specified, do nothing.
     * 
     * @param servicePrefixes prefixes of service names to start
     * @return true if the services were started, otherwise false
     */
    @Override
    public boolean startService(Collection<String> servicePrefixes) {
        if (composePropPath.isBlank() || httpHostPort.isBlank())
            return false;
        var composeRunPath = getRunningComposePath();
        if (composeRunPath != null)
            // Another project's stack, so docker's default timeout rather than ours
            exec("docker", "compose", "-f", composeRunPath, "down");
        var availableServices = listAvailableServices(composePropPath);
        var services = Strings.startsWith(availableServices, servicePrefixes);
        exec(Strings.toArray("docker", "compose", "-f", composePropPath, "up", "-d", services));
        if (services.contains("deephaven") || (services.isEmpty() && availableServices.contains("deephaven")))
            waitForEngineReady();
        System.out.println("Running Services after Start: " + listRunningServices(composePropPath));
        return true;
    }

    /**
     * Stop services that do NOT match the given prefixes and remove their docker containers. If no docker compose is
     * specified, do nothing.
     * 
     * @return true if the services were stopped, otherwise false
     */
    @Override
    public boolean stopService(Collection<String> keepServicePrefixes) {
        if (composePropPath.isBlank())
            return false;

        Set<String> services = Collections.emptySet();
        if (!keepServicePrefixes.isEmpty()) {
            services = listAvailableServices(composePropPath);
            services.removeAll(Strings.startsWith(services, keepServicePrefixes));
        }
        exec(Strings.toArray("docker", "compose", "-f", composePropPath, "down", "--timeout",
                Long.toString(stopTimeoutSecs), services));
        System.out.println("Running Services after stop: " + listRunningServices(composePropPath));
        return true;
    }

    /**
     * Stop all services, including Deephaven, and start the services that match the given prefixes
     * 
     * @param servicePrefixes the prefixes of the service names to load or none to load all
     * @return true if the services were started, otherwise false
     */
    @Override
    public boolean restartService(Collection<String> servicePrefixes) {
        stopService();
        return startService(servicePrefixes);
    }

    /**
     * Get the docker compose log since starting the Deephaven service. If no docker compose is specified, do nothing,
     * since the logs will get progressively bigger without a restart.
     * 
     * @return the text collected from docker compose log
     */
    @Override
    public String getLog() {
        if (composePropPath.isBlank() || httpHostPort.isBlank())
            return "";
        var composePath = getRunningComposePath();
        if (composePath != null)
            return exec("docker", "compose", "-f", composePath, "logs");
        return "";
    }

    void waitForEngineReady() {
        long beginTime = System.currentTimeMillis();
        while (System.currentTimeMillis() - beginTime < 30000) {
            if (getUrlStatus("http://" + httpHostPort + "/ide/"))
                return;
            Threads.sleep(100);
        }
        throw new RuntimeException("Timed out waiting for Deephaven Engine to start");
    }

    boolean getUrlStatus(String uri) {
        try {
            var url = createUrl(uri);
            var connect = url.openConnection();
            if (!(connect instanceof HttpURLConnection))
                return false;
            var httpConn = (HttpURLConnection) connect;
            var code = httpConn.getResponseCode();
            httpConn.disconnect();
            return (code == 200);
        } catch (Exception ex) {
            return false;
        }
    }

    URL createUrl(String uri) {
        try {
            return new URI(uri).toURL();
        } catch (Exception e) {
            throw new RuntimeException("Bad URL: " + uri);
        }
    }

    String getRunningComposePath() {
        var dhContainerIds = getRunningContainerIds();
        if (dhContainerIds.isEmpty())
            return null;
        var containerInfo = getContainerInfo(dhContainerIds.get(0));
        return containerInfo.composePath;
    }

    // Only compose containers, since the compose file is what gets stopped and logged. Match the image name or the
    // deephaven service name, since docker ps shows only the image id for an image pinned by digest
    List<String> getRunningContainerIds() {
        var out = exec("docker", "ps", "--filter", "label=com.docker.compose.project", "--format",
                "{{.ID}}\t{{.Image}}\t{{.Label \"com.docker.compose.service\"}}");
        return parseContainerIds(out);
    }

    ContainerInfo getContainerInfo(String containerId) {
        var out = exec("docker", "container", "inspect", containerId);
        return parseContainerInfo(out);
    }

    Set<String> listAvailableServices(String composePath) {
        var out = exec("docker", "compose", "-f", composePath, "config", "--services");
        return parseServicesList(out);
    }

    Set<String> listRunningServices(String composePath) {
        var out = exec("docker", "compose", "-f", composePath, "ps", "--services");
        return parseServicesList(out);
    }

    List<String> parseContainerIds(String dockerPsStr) {
        return dockerPsStr.lines().map(s -> s.trim().split("\t")).filter(f -> f.length >= 2)
                .filter(f -> f[1].contains("deephaven/server") || (f.length >= 3 && f[2].equals("deephaven")))
                .map(f -> f[0]).toList();
    }

    ContainerInfo parseContainerInfo(String dockerInspectStr) {
        var name = getPropValue(dockerInspectStr, "Name", "deephaven");
        var composeUri = getPropValue(dockerInspectStr, "com.docker.compose.project.config_files", "compose");
        return new ContainerInfo(name, composeUri);
    }

    Set<String> parseServicesList(String servicesStr) {
        return new LinkedHashSet<String>(servicesStr.lines().map(s -> s.trim()).filter(s -> !s.isBlank()).toList());
    }

    String getPropValue(String props, String name, String containsVal) {
        var matchName = "\"" + name + "\":";
        var lines = props.lines().map(s -> s.trim()).filter(s -> s.startsWith(matchName) && s.contains(containsVal));
        var matches = lines.toList();
        if (matches.size() < 1)
            throw new RuntimeException("Failed to find docker property: " + name + " containing: " + containsVal);
        return matches.get(0).replaceAll("\"[,]?", "").split("[:]\s*")[1].trim();
    }

    String exec(String... command) {
        // System.out.println("Exec: " + Arrays.asList(command));
        return Exec.exec(workDir, command);
    }

    record ContainerInfo(String name, String composePath) {
    };

}
