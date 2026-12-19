package com.arc.java_architecture;

import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.arc.java_architecture.repository.UserRepository;
import com.arc.java_architecture.repository.OnboardingSagaRepository;
import com.arc.java_architecture.repository.OutboxMessageRepository;
import com.arc.java_architecture.repository.UserProfileRepository;
import com.arc.java_architecture.repository.entity.OnboardingSaga;
import com.arc.java_architecture.repository.entity.User;
import com.arc.java_architecture.repository.entity.UserProfile;
import com.arc.java_architecture.repository.entity.UserStatus;
import com.arc.java_architecture.saga.OnboardingEvent;
import com.arc.java_architecture.saga.OnboardingStep;
import com.arc.java_architecture.service.UserOnboardingSagaService;
import com.jayway.jsonpath.JsonPath;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.data.redis.core.StringRedisTemplate;

@SpringBootTest
@AutoConfigureMockMvc
class AuthApiIntegrationTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private OnboardingSagaRepository sagaRepository;

    @Autowired
    private OutboxMessageRepository outboxRepository;

    @Autowired
    private UserProfileRepository profileRepository;

    @Autowired
    private UserOnboardingSagaService onboardingSagaService;

    @Autowired
    private StringRedisTemplate redisTemplate;

    private String email;
    private UUID sagaId;

    @BeforeEach
    void setUp() {
        email = "test-" + UUID.randomUUID() + "@example.com";
        sagaId = null;
    }

    @AfterEach
    void cleanUp() {
        if (sagaId != null) {
            sagaRepository.findById(sagaId).ifPresent(saga -> {
                outboxRepository.deleteBySagaId(sagaId);
                redisTemplate.opsForSet().remove("onboarding:welcome-notification-ids", sagaId.toString());
                redisTemplate.opsForList().remove(
                        "onboarding:welcome-notification-queue", 0, sagaId + ":" + saga.getUserId());
                sagaRepository.delete(saga);
            });
        }
        userRepository.findByEmail(email).ifPresent(user -> {
            sagaRepository.findAllByUserId(user.getId()).forEach(saga -> {
                outboxRepository.deleteBySagaId(saga.getId());
                sagaRepository.delete(saga);
            });
            userRepository.delete(user);
        });
    }

    @Test
    void registerLoginAndReadOwnProfile() throws Exception {
        mockMvc.perform(get("/api/users/me"))
                .andExpect(status().isUnauthorized());

        MvcResult registration = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registrationBody()))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"))
                .andReturn();
        sagaId = UUID.fromString(JsonPath.read(registration.getResponse().getContentAsString(), "$.sagaId"));
        org.junit.jupiter.api.Assertions.assertEquals(
                UserStatus.PENDING, userRepository.findByEmail(email).orElseThrow().getStatus());
        awaitOnboardingStatus(sagaId, "COMPLETED");

        String storedPassword = userRepository.findByEmail(email).orElseThrow().getPasswordHash();
        assertNotNull(storedPassword);
        assertNotEquals("correct-horse-battery", storedPassword);

        MvcResult login = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"correct-horse-battery\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String token = JsonPath.read(login.getResponse().getContentAsString(), "$.accessToken");

        mockMvc.perform(get("/api/users/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.firstName").value("Test"))
                .andExpect(jsonPath("$.lastName").value("User"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    @Test
    void duplicateRegistrationReturnsConflict() throws Exception {
        MvcResult registration = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registrationBody()))
                .andExpect(status().isAccepted())
                .andReturn();
        sagaId = UUID.fromString(JsonPath.read(registration.getResponse().getContentAsString(), "$.sagaId"));
        awaitOnboardingStatus(sagaId, "COMPLETED");

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registrationBody()))
                .andExpect(status().isConflict());
    }

    @Test
    void invalidPasswordReturnsUnauthorized() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"incorrect-password\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void prometheusMetricsAreAvailableToScraper() throws Exception {
        mockMvc.perform(get("/actuator/prometheus"))
                .andExpect(status().isOk());
    }

    @Test
    void failedWelcomeNotificationCompensatesTheUserAndProfile() throws Exception {
        User user = userRepository.saveAndFlush(new User(
                "Test", "User", email, "not-a-real-password-hash", UserStatus.PENDING));
        sagaId = UUID.randomUUID();
        OnboardingSaga saga = new OnboardingSaga(sagaId, user.getId());
        saga.queueWelcome();
        sagaRepository.saveAndFlush(saga);
        profileRepository.saveAndFlush(new UserProfile(user.getId()));

        onboardingSagaService.handle(new OnboardingEvent(
                sagaId,
                user.getId(),
                OnboardingEvent.Type.WELCOME_NOTIFICATION_FAILED,
                "simulated notification failure"));

        awaitOnboardingStatus(sagaId, "COMPENSATED");
        org.junit.jupiter.api.Assertions.assertFalse(userRepository.existsById(user.getId()));
        org.junit.jupiter.api.Assertions.assertFalse(profileRepository.existsById(user.getId()));
    }

    private String registrationBody() {
        return "{\"firstName\":\"Test\",\"lastName\":\"User\",\"email\":\"" + email
                + "\",\"password\":\"correct-horse-battery\"}";
    }

    private void awaitOnboardingStatus(UUID sagaId, String expectedStatus) throws Exception {
        long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(20);
        while (System.nanoTime() < deadline) {
            MvcResult result = mockMvc.perform(get("/api/onboarding/" + sagaId))
                    .andExpect(status().isOk())
                    .andReturn();
            String state = JsonPath.read(result.getResponse().getContentAsString(), "$.status");
            if (expectedStatus.equals(state)) {
                return;
            }
            if (("COMPLETED".equals(state) || "COMPENSATED".equals(state) || "FAILED".equals(state))
                    && !expectedStatus.equals(state)) {
                throw new AssertionError("Onboarding saga ended in " + state);
            }
            Thread.sleep(100);
        }
        throw new AssertionError("Onboarding saga did not complete before timeout");
    }
}
