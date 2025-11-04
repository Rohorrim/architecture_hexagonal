package com.wgt.imt.architecture.rest;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wgt.imt.architecture.bdd.clients.repositories.ClientRepository;
import com.wgt.imt.architecture.bdd.clients.repositories.entities.ClientEntity;
import com.wgt.imt.architecture.bdd.clients.repositories.entities.CompteEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mongodb.MongoDBContainer;
import org.testcontainers.utility.DockerImageName;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class ClientsAndComptesControllerIntegrationTest {

    private static final UUID CLIENT_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID OTHER_CLIENT_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final UUID COMPTE_ID = UUID.fromString("10000000-0000-0000-0000-000000000001");
    private static final String CLIENTS_URL = "/api/imt/v1/clients";

    @Container
    private static final MongoDBContainer MONGO =
            new MongoDBContainer(DockerImageName.parse("mongo:8.0.4"));

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ClientRepository clientRepository;

    @Autowired
    private ObjectMapper objectMapper;

    @DynamicPropertySource
    static void configureMongo(DynamicPropertyRegistry registry) {
        registry.add("spring.data.mongodb.uri", MONGO::getReplicaSetUrl);
    }

    @BeforeEach
    void seedDatabase() {
        clientRepository.deleteAll();
        clientRepository.saveAll(List.of(
                client(CLIENT_ID, "Martin", "Alice", "FEMME",
                        List.of(account(COMPTE_ID, "Courant", "COMPTE_COURANT", 125.0))),
                client(OTHER_CLIENT_ID, "Bernard", "Paul", "HOMME", List.of())
        ));
    }

    @AfterEach
    void cleanDatabase() {
        clientRepository.deleteAll();
    }

    @Test
    void shouldListClients() throws Exception {
        MvcResult result = mockMvc.perform(get(CLIENTS_URL))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode clients = objectMapper.readTree(result.getResponse().getContentAsString());
        assertEquals(2, clients.size());
        assertTrue(clients.toString().contains(CLIENT_ID.toString()));
        assertTrue(clients.toString().contains(OTHER_CLIENT_ID.toString()));
    }

    @Test
    void shouldCreateClientAndPersistIt() throws Exception {
        MvcResult result = mockMvc.perform(post(CLIENTS_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"lastname":"Durand","firstname":"Emma","genre":"FEMME"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.lastname").value("Durand"))
                .andExpect(jsonPath("$.firstname").value("Emma"))
                .andExpect(jsonPath("$.genre").value("FEMME"))
                .andReturn();

        String identifier = objectMapper.readTree(result.getResponse().getContentAsString())
                .get("identifier").asText();
        assertTrue(clientRepository.existsById(identifier));
    }

    @Test
    void shouldRejectClientWithUnknownGenre() throws Exception {
        mockMvc.perform(post(CLIENTS_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"lastname":"Durand","firstname":"Emma","genre":"AUTRE"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.type").value("BadRequestException"));
    }

    @Test
    void shouldGetOneClient() throws Exception {
        mockMvc.perform(get(CLIENTS_URL + "/" + CLIENT_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.identifier").value(CLIENT_ID.toString()))
                .andExpect(jsonPath("$.lastname").value("Martin"))
                .andExpect(jsonPath("$.firstname").value("Alice"));
    }

    @Test
    void shouldReturnNotFoundForUnknownClient() throws Exception {
        mockMvc.perform(get(CLIENTS_URL + "/" + UUID.randomUUID()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.type").value("NotFoundException"));
    }

    @Test
    void shouldPatchClientAndKeepUnspecifiedFields() throws Exception {
        mockMvc.perform(patch(CLIENTS_URL + "/" + CLIENT_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"lastname":"Durand"}
                                """))
                .andExpect(status().isNoContent());

        ClientEntity saved = clientRepository.findById(CLIENT_ID.toString()).orElseThrow();
        assertEquals("Durand", saved.getLastname());
        assertEquals("Alice", saved.getFirstname());
        assertEquals("FEMME", saved.getGenre());
    }

    @Test
    void shouldDeleteClient() throws Exception {
        mockMvc.perform(delete(CLIENTS_URL + "/" + CLIENT_ID))
                .andExpect(status().isNoContent());

        assertFalse(clientRepository.existsById(CLIENT_ID.toString()));
    }

    @Test
    void shouldListOnlyAccountsOfRequestedClient() throws Exception {
        MvcResult result = mockMvc.perform(get(comptesUrl(CLIENT_ID)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode comptes = objectMapper.readTree(result.getResponse().getContentAsString());

        assertEquals(1, comptes.size());
        assertEquals(COMPTE_ID.toString(), comptes.get(0).get("identifier").asText());

        mockMvc.perform(get(comptesUrl(OTHER_CLIENT_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void shouldCreateAccountAndPersistIt() throws Exception {
        MvcResult result = mockMvc.perform(post(comptesUrl(CLIENT_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Epargne","type":"LIVRET_A"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Epargne"))
                .andExpect(jsonPath("$.type").value("LIVRET_A"))
                .andExpect(jsonPath("$.solde").value(0.0))
                .andReturn();

        String identifier = objectMapper.readTree(result.getResponse().getContentAsString())
                .get("identifier").asText();
        awaitAccountHistory(CLIENT_ID, identifier);
        ClientEntity saved = clientRepository.findById(CLIENT_ID.toString()).orElseThrow();
        assertTrue(saved.getComptes().stream().anyMatch(compte -> identifier.equals(compte.getIdentifier())));
    }

    @Test
    void shouldRejectAccountWithUnknownType() throws Exception {
        mockMvc.perform(post(comptesUrl(CLIENT_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Epargne","type":"AUTRE"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.type").value("BadRequestException"));
    }

    @Test
    void shouldReturnNotFoundWhenCreatingAccountForUnknownClient() throws Exception {
        mockMvc.perform(post(comptesUrl(UUID.randomUUID()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Epargne","type":"LIVRET_A"}
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.type").value("NotFoundException"));
    }

    @Test
    void shouldGetOneAccountForItsClient() throws Exception {
        mockMvc.perform(get(comptesUrl(CLIENT_ID) + "/" + COMPTE_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.identifier").value(COMPTE_ID.toString()))
                .andExpect(jsonPath("$.name").value("Courant"))
                .andExpect(jsonPath("$.solde").value(125.0));
    }

    @Test
    void shouldNotExposeAccountThroughAnotherClient() throws Exception {
        mockMvc.perform(get(comptesUrl(OTHER_CLIENT_ID) + "/" + COMPTE_ID))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.type").value("RuntimeException"));
    }

    @Test
    void shouldPatchAccountAndKeepUnspecifiedFields() throws Exception {
        mockMvc.perform(patch(comptesUrl(CLIENT_ID) + "/" + COMPTE_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Epargne","solde":175.0}
                                """))
                .andExpect(status().isNoContent());

        awaitAccountHistory(CLIENT_ID, COMPTE_ID.toString());
        CompteEntity saved = findAccount(CLIENT_ID, COMPTE_ID);
        assertEquals("Epargne", saved.getName());
        assertEquals("COMPTE_COURANT", saved.getType());
        assertEquals(175.0, saved.getSolde());
    }

    @Test
    void shouldReturnServerErrorWhenUpdatingAccountThatDoesNotBelongToClient() throws Exception {
        mockMvc.perform(patch(comptesUrl(OTHER_CLIENT_ID) + "/" + COMPTE_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Epargne"}
                                """))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.type").value("RuntimeException"));
    }

    @Test
    void shouldDeleteAccountFromItsClient() throws Exception {
        mockMvc.perform(delete(comptesUrl(CLIENT_ID) + "/" + COMPTE_ID))
                .andExpect(status().isNoContent());

        ClientEntity saved = clientRepository.findById(CLIENT_ID.toString()).orElseThrow();
        assertTrue(saved.getComptes().isEmpty());
    }

    private void awaitAccountHistory(UUID clientId, String accountId) {
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            CompteEntity account = clientRepository.findById(clientId.toString())
                    .orElseThrow()
                    .getComptes()
                    .stream()
                    .filter(compte -> accountId.equals(compte.getIdentifier()))
                    .findFirst()
                    .orElseThrow();
            assertNotNull(account.getHistorique());
            assertFalse(account.getHistorique().isEmpty());
        });
    }

    private CompteEntity findAccount(UUID clientId, UUID accountId) {
        return clientRepository.findById(clientId.toString())
                .orElseThrow()
                .getComptes()
                .stream()
                .filter(compte -> accountId.toString().equals(compte.getIdentifier()))
                .findFirst()
                .orElseThrow();
    }

    private static String comptesUrl(UUID clientId) {
        return CLIENTS_URL + "/" + clientId + "/comptes";
    }

    private static ClientEntity client(UUID identifier, String lastname, String firstname, String genre,
                                       List<CompteEntity> comptes) {
        return ClientEntity.builder()
                .identifier(identifier.toString())
                .lastname(lastname)
                .firstname(firstname)
                .genre(genre)
                .comptes(comptes)
                .build();
    }

    private static CompteEntity account(UUID identifier, String name, String type, double solde) {
        return CompteEntity.builder()
                .identifier(identifier.toString())
                .name(name)
                .type(type)
                .solde(solde)
                .historique(List.of())
                .build();
    }
}
