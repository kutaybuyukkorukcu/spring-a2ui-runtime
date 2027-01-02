package com.kutaybuyukkorukcu.a2ui.runtime.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kutaybuyukkorukcu.a2ui.runtime.agent.support.CurrentUserThenComposeChatModel;
import com.kutaybuyukkorukcu.a2ui.runtime.agent.support.CurrentUserTools;
import com.kutaybuyukkorukcu.a2ui.runtime.agent.support.RecordingPlannerContributor;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.runtime.A2UiComposeExecutor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest(
        classes = A2UiAgentSecurityContextLifecycleIntegrationTest.SecurityFactsHopApp.class,
        properties = {
                "a2ui.web.stream.lifecycle-events=true",
                "a2ui.agent.tools=currentUser"
        })
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class A2UiAgentSecurityContextLifecycleIntegrationTest {

    private static final String STREAM_BODY = "{\"content\":\"Who is signed in?\"}";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CurrentUserTools currentUserTools;

    @Autowired
    private RecordingPlannerContributor plannerContributor;

    @BeforeEach
    void resetRecorders() {
        currentUserTools.reset();
        plannerContributor.reset();
    }

    @Test
    void lifecycleStreamKeepsTheSignedInUserOnFactsHopAndPlannerThenClears() throws Exception {
        streamAs("alice");

        assertThat(currentUserTools.invoked()).isTrue();
        assertThat(currentUserTools.seen())
                .as("lifecycle facts-hop @Tool must see the signed-in Authentication")
                .isNotNull();
        assertThat(currentUserTools.seen().getName()).isEqualTo("alice");

        assertThat(plannerContributor.invoked()).isTrue();
        assertThat(plannerContributor.threadName())
                .as("planner prompt contributor must run on the compose pool")
                .startsWith(A2UiComposeExecutor.THREAD_PREFIX);
        assertThat(plannerContributor.seen())
                .as("lifecycle compose after the facts hop must see the signed-in Authentication")
                .isNotNull();
        assertThat(plannerContributor.seen().getName()).isEqualTo("alice");

        currentUserTools.reset();
        plannerContributor.reset();
        streamUnauthenticated();

        assertThat(currentUserTools.invoked()).isTrue();
        assertThat(currentUserTools.seen())
                .as("a later unauthenticated lifecycle request must not leak the previous principal")
                .isNull();
        assertThat(plannerContributor.invoked()).isTrue();
        assertThat(plannerContributor.seen())
                .as("compose planner pool must not leak the previous principal on the lifecycle path")
                .isNull();
    }

    private void streamAs(String username) throws Exception {
        MvcResult started = mockMvc.perform(post("/a2ui/surface/stream")
                        .with(user(username))
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.TEXT_EVENT_STREAM)
                        .content(STREAM_BODY))
                .andExpect(request().asyncStarted())
                .andReturn();
        String body = mockMvc.perform(asyncDispatch(started))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(body).contains("event:runStarted");
        assertThat(body).contains("\"createSurface\"");
        assertThat(body).contains("[DONE]");
        assertThat(body).doesNotContain("event:error");
    }

    private void streamUnauthenticated() throws Exception {
        MvcResult started = mockMvc.perform(post("/a2ui/surface/stream")
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.TEXT_EVENT_STREAM)
                        .content(STREAM_BODY))
                .andExpect(request().asyncStarted())
                .andReturn();
        String body = mockMvc.perform(asyncDispatch(started))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(body).contains("event:runStarted");
        assertThat(body).contains("\"createSurface\"");
        assertThat(body).contains("[DONE]");
        assertThat(body).doesNotContain("event:error");
    }

    @Configuration
    @EnableAutoConfiguration
    @EnableWebSecurity
    static class SecurityFactsHopApp {

        @Bean
        CurrentUserThenComposeChatModel chatModel() {
            return new CurrentUserThenComposeChatModel();
        }

        @Bean
        ChatClient.Builder chatClientBuilder(ChatModel chatModel) {
            return ChatClient.builder(chatModel);
        }

        @Bean
        CurrentUserTools currentUserTools() {
            return new CurrentUserTools();
        }

        @Bean
        RecordingPlannerContributor recordingPlannerContributor() {
            return new RecordingPlannerContributor();
        }

        @Bean
        SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
            http.csrf(AbstractHttpConfigurer::disable)
                    .anonymous(AbstractHttpConfigurer::disable)
                    .authorizeHttpRequests(auth -> auth.anyRequest().permitAll());
            return http.build();
        }
    }
}
