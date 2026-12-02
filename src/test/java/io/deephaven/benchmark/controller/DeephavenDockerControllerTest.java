/* Copyright (c) 2022-2023 Deephaven Data Labs and Patent Pending */
package io.deephaven.benchmark.controller;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

public class DeephavenDockerControllerTest {

    @Test
    void parseContainerIds() {
        var dockerPsStr = """
        34e3c5866046\tghcr.io/deephaven/server:edge\tdeephaven
        e751ca90644e\tredpandadata/redpanda:v25.2.14\tredpanda
        5a1b2c3d4e5f\tghcr.io/deephaven/minio:RELEASE.2025-09-07T16-13-09Z\tminio-server
        1f45fcdd9e0f\t77d7d5ad19e8\tdeephaven
        9a8b7c6d5e4f\tdeephaven/server:benchmark-deephaven-v43.0-84b52661\tengine
        0c1d2e3f4a5b\t0b1c2d3e4f5a\tminio-bucket

        """;
        var c = new DeephavenDockerController(null, null, 0);
        var ids = c.parseContainerIds(dockerPsStr);
        assertEquals("[34e3c5866046, 1f45fcdd9e0f, 9a8b7c6d5e4f]", ids.toString(), "Wrong deephaven container ids");
        ids = c.parseContainerIds("Nothing");
        assertTrue(ids.isEmpty(), "No container ids should have been found");
        ids = c.parseContainerIds("");
        assertTrue(ids.isEmpty(), "No container ids should have been found");
    }

    @Test
    void parseContainerInfo() {
        var dockerInspectStr = """
        {"Image": "sha256:d9187a1d0db6adfcb4e35617e3a3205053cd091e3e2f396ae1a9b08440d65f78",}
        "ResolvConfPath": "/var/lib/docker/containers/04cf278a6a739476cce9e8393f07538c75c8b1ac87c58351d/resolv.conf",
        "HostName": "deephaven",
        
             "Name": "/deephaven-edge-deephaven-1",
        "RestartCount": 0,
        "Driver": "overlay2",
        "com.docker.compose.project.config_files": "/home/stan/Deephaven/deephaven-edge/docker-compose.yml",
        """;
        var c = new DeephavenDockerController(null, null, 0);
        var info = c.parseContainerInfo(dockerInspectStr);
        assertEquals("/deephaven-edge-deephaven-1", info.name(), "Wrong deephaven container name");
        assertEquals("/home/stan/Deephaven/deephaven-edge/docker-compose.yml", info.composePath(),
                "Wrong deephaven container compose uri");
    }

    @Test
    void parseServicesList() {
        var dockerServicesStr = """
        deephaven
            minio
        minio-bucket
            redpanda

        """;
        var c = new DeephavenDockerController(null, null, 0);
        var services = c.parseServicesList(dockerServicesStr);
        assertEquals("[deephaven, minio, minio-bucket, redpanda]", services.toString(), "Bad services list");
    }

}
