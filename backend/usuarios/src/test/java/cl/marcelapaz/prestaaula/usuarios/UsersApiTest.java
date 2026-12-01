package cl.marcelapaz.prestaaula.usuarios;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@AutoConfigureMockMvc
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:usuarios-test")
class UsersApiTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;

    @Test
    void registraSoloDocentesYRevocaLaSesion() throws Exception {
        var body = """
                {"name":"Elena Silva","email":"elenasilva@colegio.cl","password":"Clase2026","role":"ENCARGADO_CRA"}
                """;
        var result = mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.user.role").value("DOCENTE"))
                .andExpect(jsonPath("$.user.passwordHash").doesNotExist()).andReturn();
        String token = "Bearer " + json.readTree(result.getResponse().getContentAsString()).get("token").asText();
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isConflict());
        mvc.perform(get("/api/users/me").header("Authorization", token)).andExpect(status().isOk());
        mvc.perform(delete("/api/auth/logout").header("Authorization", token)).andExpect(status().isNoContent());
        mvc.perform(get("/api/users/me").header("Authorization", token)).andExpect(status().isUnauthorized());
    }

    @Test
    void protegeLaDisponibilidadYDetectaSuperposicion() throws Exception {
        String token = login("docente@marcelapaz.cl", "Docente123");
        String other = login("docente2@marcelapaz.cl", "Docente123");
        String cra = login("cra@marcelapaz.cl", "Cra12345");
        var body = """
                {"dayOfWeek":2,"startBlock":1,"endBlock":3}
                """;
        var result = mvc.perform(post("/api/availability").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andReturn();
        long id = json.readTree(result.getResponse().getContentAsString()).get("id").asLong();
        mvc.perform(post("/api/availability").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isConflict());
        mvc.perform(get("/api/availability").header("Authorization", cra)).andExpect(status().isForbidden());
        mvc.perform(delete("/api/availability/{id}", id).header("Authorization", other))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/availability").header("Authorization", token)).andExpect(jsonPath("$[0].id").value(id));
        mvc.perform(delete("/api/availability/{id}", id).header("Authorization", token)).andExpect(status().isNoContent());
        mvc.perform(get("/api/availability").header("Authorization", token)).andExpect(jsonPath("$").isEmpty());
    }

    private String login(String email, String password) throws Exception {
        var response = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(new UsersController.Credentials(email, password))))
                .andExpect(status().isOk()).andReturn().getResponse();
        return "Bearer " + json.readTree(response.getContentAsString()).get("token").asText();
    }
}
