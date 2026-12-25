/*
 * Copyright (c) 2026 Nidhal Ben Yarou
 * 
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 * 
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 * 
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 * 
 */
package dev.flowrunner.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.flowrunner.execution.DimensionPath;
import dev.flowrunner.execution.DimensionPathResolver;
import dev.flowrunner.properties.FlowDimensionInstance;
import dev.flowrunner.properties.FlowProperties;
import dev.flowrunner.storage.JsonFileStore;
import dev.flowrunner.validation.FlowConfigurationValidationException;
import lombok.RequiredArgsConstructor;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.TestConstructor;
import org.springframework.test.context.TestConstructor.AutowireMode;

import java.io.IOException;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Covers {@link ConfigurationService} and {@link AllowedHostFilter}: instances are replaced and saved while hidden
 * values are kept, invalid instances change nothing, and requests for another host name are refused.
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "spring.config.location=classpath:/flow-test-execution.yaml",
                "flowrunner.storage.directory=target/flowrunner-storage/configuration"
        })
@RequiredArgsConstructor
@TestConstructor(autowireMode = AutowireMode.ALL)
class ConfigurationServiceTests {

    private final FlowrunnerApiController controller;
    private final DimensionPathResolver pathResolver;
    private final FlowProperties flowProperties;
    private final JsonFileStore fileStore;

    @LocalServerPort
    private int port;

    @Test
    void savedInstancesAreUsedAndKeepHiddenValues() {
        List<FlowDimensionInstance> instances =
                new ArrayList<>(controller.getConfiguration().getBody().configuration());
        FlowDimensionInstance dev = instances.getFirst();
        assertThat(dev.getMetadata()).containsEntry("password", ConfigurationMasker.MASK);
        dev.getMetadata().put("version", 7);

        controller.saveConfiguration(instances);

        DimensionPath path = pathResolver.resolve(Map.of("application", "customer"));
        assertThat(path.version()).contains(7);
        assertThat(path.credentials().orElseThrow().password()).isEqualTo("secret-of-carol");
        assertThat(flowProperties.configuration()).hasSize(1);
        assertThat(fileStore.read("configuration.json", ConfigurationService.SavedConfiguration.class)).isPresent();
    }

    @Test
    void invalidInstancesChangeNothing() {
        assertThatThrownBy(() -> controller.saveConfiguration(List.of()))
                .isInstanceOf(FlowConfigurationValidationException.class)
                .hasMessageContaining("Missing required dimension 'environment'");
        assertThat(flowProperties.configuration()).hasSize(1);
    }

    @Test
    void newHiddenValueMustBeEntered() {
        FlowDimensionInstance instance = new FlowDimensionInstance();
        instance.setDimension("environment");
        instance.setKey("new");
        instance.setMetadata(Map.of("password", ConfigurationMasker.MASK));

        assertThatThrownBy(() -> controller.saveConfiguration(List.of(instance)))
                .hasMessage("A hidden value has no current value to keep, enter it again");
    }

    @Test
    void otherHostNamesAreRefused() throws IOException {
        assertThat(statusLineFor("localhost")).contains("200");
        assertThat(statusLineFor("attacker.example")).contains("403");
    }

    /**
     * Written by hand because HTTP clients don't let the Host header be changed.
     */
    private String statusLineFor(String host) throws IOException {
        try (Socket socket = new Socket("localhost", port)) {
            socket.getOutputStream().write(
                    "GET /api/flowrunner/config HTTP/1.1\r\nHost: %s:%d\r\nConnection: close\r\n\r\n"
                            .formatted(host, port)
                            .getBytes(StandardCharsets.US_ASCII));
            return new String(socket.getInputStream().readAllBytes(), StandardCharsets.UTF_8).lines().findFirst().orElse("");
        }
    }
}
