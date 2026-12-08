package com.dashboard.finance_api.seguranca;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Date;
import java.util.concurrent.ThreadLocalRandom;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;
import com.dashboard.finance_api.apoio.Textos;
import com.dashboard.finance_api.entity.Usuario;
import com.dashboard.finance_api.repository.UsuarioRepository;
import com.dashboard.finance_api.seguranca.ClienteHttp.Resposta;
import com.dashboard.finance_api.service.ConsultaCnpjService;
import com.dashboard.finance_api.service.EmailService;
import com.dashboard.finance_api.service.GeminiClient;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.password.PasswordEncoder;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;

@Tag("seguranca")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "server.address=127.0.0.1",
        "spring.sql.init.mode=always",
        "spring.sql.init.schema-locations=file:db/schema.sql",
        "api.security.token.secret=segredo-so-dos-testes-de-seguranca-0123456789",
        "api.ai.secret-key=nao-usada",
        "app.cors.allowed-origins=http://localhost:5500",
        "app.front.url=http://localhost:5500",
        "app.default.user1.nome=Alice Teste",
        "app.default.user1.email=alice@teste.local",
        "app.default.user1.senha=senha-ficticia-alice-123",
        "app.default.user2.nome=Bruno Teste",
        "app.default.user2.email=bruno@teste.local",
        "app.default.user2.senha=senha-ficticia-bruno-123",
        "app.totp.chave=AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8=",
        "server.forward-headers-strategy=native"
})
class SegurancaApiTest {

    private static final String ALICE = "alice@teste.local";
    private static final String SENHA_ALICE = "senha-ficticia-alice-123";
    private static final String BRUNO = "bruno@teste.local";
    private static final String SENHA_BRUNO = "senha-ficticia-bruno-123";
    private static final String ORIGEM_LIBERADA = "http://localhost:5500";

    private static final ObjectMapper JSON = new ObjectMapper();

    @MockitoBean
    private GeminiClient gemini;

    @MockitoBean
    private EmailService email;

    @MockitoBean
    private ConsultaCnpjService consultaCnpj;

    @LocalServerPort
    private int porta;

    @Autowired
    private UsuarioRepository usuarios;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @DynamicPropertySource
    static void bancoDescartavel(DynamicPropertyRegistry registro) {
        String host = obrigatoria("SEG_DB_HOST");
        String portaBanco = System.getenv().getOrDefault("SEG_DB_PORT", "3306");
        registro.add("spring.datasource.url", () -> "jdbc:mysql://" + host + ":" + portaBanco
                + "/dashboard?createDatabaseIfNotExist=true&serverTimezone=UTC&allowPublicKeyRetrieval=true&sslMode=DISABLED");
        registro.add("spring.datasource.username", () -> System.getenv().getOrDefault("SEG_DB_USER", "root"));
        registro.add("spring.datasource.password", () -> obrigatoria("SEG_DB_PASSWORD"));
    }

    private static String obrigatoria(String nome) {
        String valor = System.getenv(nome);
        if (valor == null || valor.isBlank()) {
            throw new IllegalStateException(nome + " não definida: rode pelo testar-seguranca.sh ou pelo pipeline.");
        }
        return valor;
    }

    private ClienteHttp api() {
        return new ClienteHttp(porta);
    }

    private Resposta login(String usuario, String senha) {
        return api().enviar(api().json("POST", "/api/usuarios/login",
                "{\"email\":\"" + usuario + "\",\"senha\":\"" + senha + "\"}"));
    }

    private String token(String usuario, String senha) {
        Resposta r = login(usuario, senha);
        assertThat(r.status()).as("login de " + usuario).isEqualTo(200);
        String cookie = r.header("Set-Cookie");
        return cookie.substring("token=".length(), cookie.indexOf(';'));
    }

    private JsonNode corpo(Resposta r) {
        try {
            return JSON.readTree(r.corpo());
        } catch (IOException e) {
            throw new IllegalStateException("resposta não é JSON: " + r.corpo(), e);
        }
    }

    private long criarTransacao(String token, String descricao) {
        Resposta r = api().enviar(api().json("POST", "/api/transacoes", "{\"descricao\":\"" + descricao
                + "\",\"amount\":12.50,\"dataGasto\":\"2026-11-05\",\"tipoTransacao\":\"SAIDA\",\"tipoOrigem\":\"DINHEIRO\"}")
                .comToken(token));
        assertThat(r.status()).as(r.corpo()).isEqualTo(201);
        return corpo(r).get("id").asLong();
    }

    private long criarCategoria(String token) {
        String cor = String.format("#%06x", ThreadLocalRandom.current().nextInt(0x1000000));
        String nome = "Cat " + Long.toHexString(System.nanoTime());
        Resposta r = api().enviar(api().json("POST", "/api/categorias",
                "{\"nomeCategoria\":\"" + nome + "\",\"corHex\":\"" + cor + "\",\"limiteAlerta\":100}").comToken(token));
        assertThat(r.status()).as(r.corpo()).isIn(200, 201);
        return corpo(r).get("id").asLong();
    }

    private static void semDetalhesInternos(Resposta r) {
        assertThat(r.corpo()).doesNotContain("Exception", "at com.", "at org.", "SQL", "jdbc", "Hibernate", "trace");
    }

    @Test
    void semLoginNadaResponde() {
        for (String caminho : new String[] { "/api/transacoes", "/api/categorias", "/api/usuarios/me",
                "/api/usuarios/me/orcamentos", "/api/transacoes/importacoes", "/api/transacoes/relatorio-anual?ano=2026" }) {
            assertThat(api().enviar(api().get(caminho)).status()).as(caminho).isEqualTo(401);
        }
        Resposta upload = api().enviar(api().arquivo("/api/transacoes/upload", "c.pdf", "application/pdf",
                Textos.arquivoDeTeste("comprovante-teste-boleto.pdf")));
        assertThat(upload.status()).isEqualTo(401);
    }

    @Test
    void tokenInventadoOuAssinadoComOutraChaveERecusado() {
        assertThat(api().enviar(api().get("/api/usuarios/me").comToken("abc.def.ghi")).status()).isEqualTo(401);

        String forjado = JWT.create().withIssuer("finance-api").withSubject(ALICE).withClaim("ver", 0)
                .withExpiresAt(new Date(System.currentTimeMillis() + 3_600_000))
                .sign(Algorithm.HMAC256("chave-do-invasor-que-nao-e-a-da-api-000000"));
        assertThat(api().enviar(api().get("/api/usuarios/me").comToken(forjado)).status()).isEqualTo(401);

        String semAssinatura = JWT.create().withIssuer("finance-api").withSubject(ALICE).withClaim("ver", 0)
                .sign(Algorithm.none());
        assertThat(api().enviar(api().get("/api/usuarios/me").comToken(semAssinatura)).status()).isEqualTo(401);
    }

    @Test
    void cookieSemOHeaderAntiCsrfEIgnorado() {
        String token = token(ALICE, SENHA_ALICE);
        assertThat(api().enviar(api().get("/api/usuarios/me").comToken(token)).status()).isEqualTo(200);
        assertThat(api().enviar(api().get("/api/usuarios/me").comToken(token).semHeaderAntiCsrf()).status()).isEqualTo(401);
    }

    @Test
    void loginDevolveCookieProtegidoENuncaOTokenNoCorpo() {
        Resposta r = login(ALICE, SENHA_ALICE);
        String cookie = r.header("Set-Cookie");
        assertThat(cookie).startsWith("token=").contains("HttpOnly").containsIgnoringCase("SameSite=Strict");
        String token = cookie.substring("token=".length(), cookie.indexOf(';'));
        assertThat(r.corpo()).doesNotContain(token).doesNotContain("\"senha\"").doesNotContain("$2a$");
    }

    @Test
    void respostasNuncaTrazemSenhaNemHash() {
        Resposta me = api().enviar(api().get("/api/usuarios/me").comToken(token(ALICE, SENHA_ALICE)));
        assertThat(me.status()).isEqualTo(200);
        assertThat(me.corpo()).doesNotContain("\"senha\"").doesNotContain("$2a$").doesNotContain("versaoToken");
    }

    @Test
    void logoutInvalidaOTokenAntigo() {
        String token = token(ALICE, SENHA_ALICE);
        Resposta logout = api().enviar(api().json("POST", "/api/usuarios/logout", "{}").comToken(token));
        assertThat(logout.status()).isEqualTo(204);
        assertThat(logout.header("Set-Cookie")).contains("Max-Age=0");
        assertThat(api().enviar(api().get("/api/usuarios/me").comToken(token)).status()).isEqualTo(401);
    }

    @Test
    void umUsuarioNaoVeNemMexeNosDadosDoOutro() {
        String alice = token(ALICE, SENHA_ALICE);
        String bruno = token(BRUNO, SENHA_BRUNO);
        long transacao = criarTransacao(alice, "SO DA ALICE");
        long categoria = criarCategoria(alice);
        long idAlice = corpo(api().enviar(api().get("/api/usuarios/me").comToken(alice))).get("id").asLong();

        assertThat(api().enviar(api().get("/api/categorias/" + categoria).comToken(bruno)).status()).isEqualTo(404);
        assertThat(api().enviar(api().json("PUT", "/api/categorias/" + categoria,
                "{\"nomeCategoria\":\"Roubada\",\"corHex\":\"#000001\",\"limiteAlerta\":1}").comToken(bruno)).status()).isEqualTo(404);
        assertThat(api().enviar(api().delete("/api/categorias/" + categoria).comToken(bruno)).status()).isEqualTo(404);

        assertThat(api().enviar(api().json("PUT", "/api/transacoes/" + transacao, "{\"descricao\":\"ALTERADA\",\"amount\":1,"
                + "\"dataGasto\":\"2026-11-05\",\"tipoTransacao\":\"SAIDA\",\"tipoOrigem\":\"DINHEIRO\"}").comToken(bruno)).status()).isEqualTo(404);
        assertThat(api().enviar(api().json("PATCH", "/api/transacoes/" + transacao + "/categoria", "{\"categoriaId\":null}")
                .comToken(bruno)).status()).isEqualTo(404);
        assertThat(api().enviar(api().json("PATCH", "/api/transacoes/" + transacao + "/confirmar", "{}").comToken(bruno)).status()).isEqualTo(404);
        assertThat(api().enviar(api().get("/api/transacoes/" + transacao + "/parecidas").comToken(bruno)).status()).isEqualTo(404);
        assertThat(api().enviar(api().delete("/api/transacoes/" + transacao).comToken(bruno)).status()).isEqualTo(404);
        assertThat(api().enviar(api().get("/api/transacoes/usuario/" + idAlice).comToken(bruno)).status()).isEqualTo(403);

        assertThat(api().enviar(api().get("/api/transacoes").comToken(bruno)).corpo()).doesNotContain("SO DA ALICE");
        assertThat(api().enviar(api().get("/api/categorias").comToken(bruno)).corpo()).doesNotContain("\"id\":" + categoria + ",");

        Resposta daAlice = api().enviar(api().get("/api/transacoes").comToken(alice));
        assertThat(daAlice.corpo()).contains("SO DA ALICE");
    }

    @Test
    void uploadDeUmUsuarioNaoPodeSerApagadoPeloOutro() {
        String alice = token(ALICE, SENHA_ALICE);
        Resposta envio = api().enviar(api().arquivo("/api/transacoes/upload", "comprovante.pdf", "application/pdf",
                Textos.arquivoDeTeste("comprovante-teste-pix-enviado.pdf")).comToken(alice));
        assertThat(envio.status()).as(envio.corpo()).isIn(200, 201, 409);
        JsonNode historico = corpo(api().enviar(api().get("/api/transacoes/importacoes").comToken(alice)));
        assertThat(historico.isArray() && historico.size() > 0).as(historico.toString()).isTrue();
        long importacao = historico.get(0).get("id").asLong();

        String bruno = token(BRUNO, SENHA_BRUNO);
        assertThat(api().enviar(api().delete("/api/transacoes/importacoes/" + importacao).comToken(bruno)).status()).isEqualTo(404);
        assertThat(api().enviar(api().get("/api/transacoes/importacoes").comToken(bruno)).corpo())
                .doesNotContain("\"id\":" + importacao + ",");
    }

    @Test
    void categoriaDeOutroUsuarioNaoPodeSerUsada() {
        long daAlice = criarCategoria(token(ALICE, SENHA_ALICE));
        String bruno = token(BRUNO, SENHA_BRUNO);
        Resposta r = api().enviar(api().json("POST", "/api/transacoes", "{\"descricao\":\"TESTE\",\"amount\":5,"
                + "\"dataGasto\":\"2026-11-05\",\"tipoTransacao\":\"SAIDA\",\"tipoOrigem\":\"DINHEIRO\",\"categoria\":{\"id\":" + daAlice + "}}")
                .comToken(bruno));
        assertThat(r.status()).isEqualTo(400);
        assertThat(r.corpo()).doesNotContain("Cat ");
    }

    @Test
    void camposQueSoOServidorDefineSaoIgnorados() {
        String alice = token(ALICE, SENHA_ALICE);
        long existente = criarTransacao(alice, "NAO PODE SER SOBRESCRITA");
        Resposta r = api().enviar(api().json("POST", "/api/transacoes", "{\"id\":" + existente + ",\"descricao\":\"CAMPOS PROTEGIDOS\",\"amount\":7,"
                + "\"dataGasto\":\"2026-11-05\",\"tipoTransacao\":\"SAIDA\",\"tipoOrigem\":\"DINHEIRO\","
                + "\"status\":\"PENDENTE\",\"pagamentoId\":999,\"estornoDe\":998,\"usuario\":{\"id\":2}}").comToken(alice));
        assertThat(r.status()).as(r.corpo()).isEqualTo(201);
        JsonNode t = corpo(r);
        assertThat(t.get("id").asLong()).isNotEqualTo(existente);
        assertThat(api().enviar(api().get("/api/transacoes").comToken(alice)).corpo()).contains("NAO PODE SER SOBRESCRITA");
        assertThat(t.get("status").asText()).isEqualTo("CONFIRMADA");
        assertThat(t.path("pagamentoId").isNull()).isTrue();
        assertThat(t.path("estornoDe").isNull()).isTrue();
        assertThat(api().enviar(api().get("/api/transacoes").comToken(token(BRUNO, SENHA_BRUNO))).corpo())
                .doesNotContain("CAMPOS PROTEGIDOS");
    }

    @Test
    void valoresEDatasAbsurdosSaoRecusados() {
        String alice = token(ALICE, SENHA_ALICE);
        String[] invalidos = {
                "{\"descricao\":\"NEGATIVO\",\"amount\":-10,\"dataGasto\":\"2026-11-05\",\"tipoTransacao\":\"SAIDA\",\"tipoOrigem\":\"DINHEIRO\"}",
                "{\"descricao\":\"GIGANTE\",\"amount\":1000000000000000,\"dataGasto\":\"2026-11-05\",\"tipoTransacao\":\"SAIDA\",\"tipoOrigem\":\"DINHEIRO\"}",
                "{\"descricao\":\"ANTIGA\",\"amount\":10,\"dataGasto\":\"1800-01-01\",\"tipoTransacao\":\"SAIDA\",\"tipoOrigem\":\"DINHEIRO\"}",
                "{\"descricao\":\"\",\"amount\":10,\"dataGasto\":\"2026-11-05\",\"tipoTransacao\":\"SAIDA\",\"tipoOrigem\":\"DINHEIRO\"}",
                "{\"descricao\":\"" + "X".repeat(300) + "\",\"amount\":10,\"dataGasto\":\"2026-11-05\",\"tipoTransacao\":\"SAIDA\",\"tipoOrigem\":\"DINHEIRO\"}",
                "{\"descricao\":\"NOTA A MAO\",\"amount\":10,\"dataGasto\":\"2026-11-05\",\"tipoTransacao\":\"SAIDA\",\"tipoOrigem\":\"NOTA_FISCAL\"}"
        };
        for (String corpo : invalidos) {
            Resposta r = api().enviar(api().json("POST", "/api/transacoes", corpo).comToken(alice));
            assertThat(r.status()).as(corpo.substring(0, Math.min(60, corpo.length()))).isEqualTo(400);
            semDetalhesInternos(r);
        }
    }

    @Test
    void htmlNaDescricaoEGuardadoComoTextoEARespostaEJson() {
        String alice = token(ALICE, SENHA_ALICE);
        long id = criarTransacao(alice, "<script>alert(1)</script>");
        Resposta lista = api().enviar(api().get("/api/transacoes").comToken(alice));
        assertThat(lista.header("Content-Type")).startsWith("application/json");
        assertThat(lista.header("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(lista.corpo()).contains("\"id\":" + id);
    }

    @Test
    void headersDeSegurancaEmTodaResposta() {
        Resposta r = api().enviar(api().get("/api/usuarios/me").comToken(token(ALICE, SENHA_ALICE)));
        assertThat(r.header("Content-Security-Policy")).contains("default-src 'none'").contains("frame-ancestors 'none'");
        assertThat(r.header("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(r.header("X-Frame-Options")).isEqualTo("DENY");
        assertThat(r.header("Referrer-Policy")).isEqualTo("no-referrer");
        assertThat(r.header("Cache-Control")).contains("no-store");
    }

    @Test
    void relatorioNaoFicaEmCache() {
        String alice = token(ALICE, SENHA_ALICE);
        criarTransacao(alice, "PARA O RELATORIO");
        Resposta r = api().enviar(api().get("/api/transacoes/relatorio-anual?ano=2026&formato=pdf").comToken(alice));
        assertThat(r.status()).isEqualTo(200);
        assertThat(r.header("Cache-Control")).contains("no-store");
    }

    @Test
    void corsSoLiberaOFrontConfigurado() {
        Resposta invasor = api().enviar(api().options("/api/transacoes").semHeaderAntiCsrf()
                .header("Origin", "https://site-do-invasor.example")
                .header("Access-Control-Request-Method", "GET")
                .header("Access-Control-Request-Headers", "x-requested-with"));
        assertThat(invasor.header("Access-Control-Allow-Origin")).isEmpty();

        Resposta front = api().enviar(api().options("/api/transacoes").semHeaderAntiCsrf()
                .header("Origin", ORIGEM_LIBERADA)
                .header("Access-Control-Request-Method", "GET")
                .header("Access-Control-Request-Headers", "x-requested-with"));
        assertThat(front.header("Access-Control-Allow-Origin")).isEqualTo(ORIGEM_LIBERADA);
        assertThat(front.header("Access-Control-Allow-Credentials")).isEqualTo("true");
    }

    @Test
    void loginErradoDaAMesmaRespostaExistaOUsuarioOuNao() {
        Resposta senhaErrada = login(BRUNO, "senha-errada-qualquer");
        Resposta naoExiste = login("ninguem@teste.local", "senha-errada-qualquer");
        assertThat(senhaErrada.status()).isEqualTo(401);
        assertThat(naoExiste.status()).isEqualTo(401);
        assertThat(senhaErrada.corpo()).isEqualTo(naoExiste.corpo());
        assertThat(senhaErrada.header("Set-Cookie")).isEmpty();
    }

    @Test
    void loginTravaDepoisDeCincoErros() {
        String alvo = "alvo-de-forca-bruta@teste.local";
        for (int i = 1; i <= 5; i++) {
            assertThat(login(alvo, "chute-" + i).status()).as("tentativa " + i).isEqualTo(401);
        }
        assertThat(login(alvo, "chute-6").status()).isEqualTo(429);
    }

    // Na VM tudo chega do tailscale serve (127.0.0.1), que informa o aparelho no X-Forwarded-For.
    @Test
    void travaPorEnderecoSoTravaOAparelhoQueErrou() {
        String aparelhoAtacante = "100.64.0.66";
        for (int i = 0; i < 30; i++) {
            Resposta r = api().enviar(api().json("POST", "/api/usuarios/login",
                    "{\"email\":\"chute-" + i + "@teste.local\",\"senha\":\"errada\"}").header("X-Forwarded-For", aparelhoAtacante));
            assertThat(r.status()).as("tentativa " + (i + 1)).isEqualTo(401);
        }
        String loginBruno = "{\"email\":\"" + BRUNO + "\",\"senha\":\"" + SENHA_BRUNO + "\"}";
        assertThat(api().enviar(api().json("POST", "/api/usuarios/login", loginBruno)
                .header("X-Forwarded-For", aparelhoAtacante)).status()).isEqualTo(429);
        // Endereço inventado à esquerda não engana: 100.x não é tratado como proxy, vale o último da lista.
        assertThat(api().enviar(api().json("POST", "/api/usuarios/login", loginBruno)
                .header("X-Forwarded-For", "100.64.0.99, " + aparelhoAtacante)).status()).isEqualTo(429);
        assertThat(api().enviar(api().json("POST", "/api/usuarios/login", loginBruno)
                .header("X-Forwarded-For", "100.64.0.77")).status()).as("outro aparelho entra").isEqualTo(200);
        assertThat(login(BRUNO, SENHA_BRUNO).status()).as("sem o header (PC local)").isEqualTo(200);
    }

    @Test
    void esqueciASenhaRespondeIgualExistaOEmailOuNao() {
        Resposta existe = api().enviar(api().json("POST", "/api/usuarios/esqueci-senha", "{\"email\":\"" + BRUNO + "\"}"));
        Resposta naoExiste = api().enviar(api().json("POST", "/api/usuarios/esqueci-senha", "{\"email\":\"fantasma@teste.local\"}"));
        assertThat(existe.status()).isEqualTo(200);
        assertThat(naoExiste.status()).isEqualTo(200);
        assertThat(existe.corpo()).isEqualTo(naoExiste.corpo());
    }

    @Test
    void pedirOutroLinkLogoEmSeguidaPedeParaAguardarExistaOEmailOuNao() {
        for (String email : new String[] { ALICE, "outro-fantasma@teste.local" }) {
            String corpo = "{\"email\":\"" + email + "\"}";
            assertThat(api().enviar(api().json("POST", "/api/usuarios/esqueci-senha", corpo)).status()).isEqualTo(200);
            assertThat(api().enviar(api().json("POST", "/api/usuarios/esqueci-senha", corpo)).status()).isEqualTo(429);
        }
    }

    @Test
    void linkDeRedefinicaoInventadoERecusado() {
        Resposta r = api().enviar(api().json("POST", "/api/usuarios/redefinir-senha",
                "{\"token\":\"token-inventado-pelo-invasor\",\"novaSenha\":\"nova-senha-bem-grande-123\"}"));
        assertThat(r.status()).isEqualTo(400);
        semDetalhesInternos(r);
        assertThat(login(ALICE, SENHA_ALICE).status()).isEqualTo(200);
    }

    @Test
    void conferirLinkInventadoDizQueNaoValeSemPrecisarDeLogin() {
        Resposta r = api().enviar(api().json("POST", "/api/usuarios/redefinir-senha/verificar",
                "{\"token\":\"token-inventado-pelo-invasor\"}"));
        assertThat(r.status()).isEqualTo(200);
        assertThat(r.corpo()).contains("\"valido\":false");
        semDetalhesInternos(r);
    }

    // Implementação própria do TOTP no teste: confere que a API fala o mesmo padrão que os apps autenticadores.
    private static String codigoTotp(String segredoBase32, long deslocamento) throws Exception {
        String alfabeto = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
        ByteBuffer chave = ByteBuffer.allocate(segredoBase32.length() * 5 / 8);
        int buffer = 0, bits = 0;
        for (char c : segredoBase32.toCharArray()) {
            buffer = (buffer << 5) | alfabeto.indexOf(c);
            bits += 5;
            if (bits >= 8) { chave.put((byte) (buffer >> (bits - 8))); bits -= 8; }
        }
        Mac mac = Mac.getInstance("HmacSHA1");
        mac.init(new SecretKeySpec(chave.array(), "HmacSHA1"));
        byte[] h = mac.doFinal(ByteBuffer.allocate(8).putLong(System.currentTimeMillis() / 30000 + deslocamento).array());
        int i = h[h.length - 1] & 0x0f;
        int n = ((h[i] & 0x7f) << 24) | ((h[i + 1] & 0xff) << 16) | ((h[i + 2] & 0xff) << 8) | (h[i + 3] & 0xff);
        return String.format("%06d", n % 1_000_000);
    }

    private static String cookie(Resposta r, String nome) {
        return r.headers().allValues("Set-Cookie").stream().filter(c -> c.startsWith(nome + "="))
                .map(c -> c.substring(nome.length() + 1, c.indexOf(';'))).findFirst().orElse(null);
    }

    @Test
    void verificacaoEmDuasEtapasDoComecoAoFim() throws Exception {
        String email = "carla-2fa@teste.local", senha = "senha-ficticia-carla-123";
        usuarios.save(new Usuario(null, "Carla Teste", email, passwordEncoder.encode(senha)));
        String sessaoAntiga = token(email, senha);

        // Ativar exige a senha atual e um código certo do app.
        assertThat(api().enviar(api().json("POST", "/api/usuarios/me/duas-etapas/iniciar", "{\"senha\":\"errada\"}")
                .comToken(sessaoAntiga)).status()).isEqualTo(400);
        Resposta iniciar = api().enviar(api().json("POST", "/api/usuarios/me/duas-etapas/iniciar",
                "{\"senha\":\"" + senha + "\"}").comToken(sessaoAntiga));
        assertThat(iniciar.status()).as(iniciar.corpo()).isEqualTo(200);
        String segredo = corpo(iniciar).get("segredo").asText();
        assertThat(corpo(iniciar).get("qrCode").asText()).startsWith("data:image/svg+xml;base64,");
        assertThat(usuarios.findByEmail(email).orElseThrow().getTotpSegredo()).as("cifrado no banco").doesNotContain(segredo);

        assertThat(api().enviar(api().json("POST", "/api/usuarios/me/duas-etapas/confirmar", "{\"codigo\":\"000000\"}")
                .comToken(sessaoAntiga)).status()).isEqualTo(400);
        String codigoDoApp = codigoTotp(segredo, 0);
        Resposta confirmar = api().enviar(api().json("POST", "/api/usuarios/me/duas-etapas/confirmar",
                "{\"codigo\":\"" + codigoDoApp + "\"}").comToken(sessaoAntiga));
        assertThat(confirmar.status()).as(confirmar.corpo()).isEqualTo(200);
        List<String> recuperacao = JSON.convertValue(corpo(confirmar).get("codigosRecuperacao"), JSON.getTypeFactory()
                .constructCollectionType(List.class, String.class));
        assertThat(recuperacao).hasSize(8).allMatch(c -> c.matches("[A-Z2-9]{5}-[A-Z2-9]{5}"));
        assertThat(api().enviar(api().get("/api/usuarios/me").comToken(sessaoAntiga)).status())
                .as("ligar desconecta os outros aparelhos").isEqualTo(401);
        assertThat(api().enviar(api().get("/api/usuarios/me").comToken(cookie(confirmar, "token"))).status()).isEqualTo(200);

        // Senha certa não dá sessão: só o passe da 2ª etapa, que não abre nada.
        Resposta login = login(email, senha);
        assertThat(login.status()).isEqualTo(200);
        assertThat(corpo(login).get("duasEtapas").asBoolean()).isTrue();
        assertThat(cookie(login, "token")).isNull();
        String passe = cookie(login, "token_2fa");
        assertThat(passe).isNotBlank();
        assertThat(api().enviar(api().get("/api/usuarios/me").comToken(passe)).status()).isEqualTo(401);

        Resposta repetido = api().enviar(api().json("POST", "/api/usuarios/login/codigo",
                "{\"codigo\":\"" + codigoDoApp + "\"}").comCookie("token_2fa=" + passe));
        assertThat(repetido.status()).as("o mesmo código do app não vale duas vezes").isEqualTo(401);
        assertThat(api().enviar(api().json("POST", "/api/usuarios/login/codigo",
                "{\"codigo\":\"" + recuperacao.get(0) + "\"}")).status()).as("sem o passe").isEqualTo(401);

        Resposta entrou = api().enviar(api().json("POST", "/api/usuarios/login/codigo",
                "{\"codigo\":\"" + recuperacao.get(0).toLowerCase() + "\"}").comCookie("token_2fa=" + passe));
        assertThat(entrou.status()).as(entrou.corpo()).isEqualTo(200);
        assertThat(corpo(entrou).get("codigosRestantes").asInt()).isEqualTo(7);
        assertThat(api().enviar(api().get("/api/usuarios/me").comToken(cookie(entrou, "token"))).status()).isEqualTo(200);
        semDetalhesInternos(entrou);
        assertThat(entrou.corpo()).doesNotContain(segredo, "totpSegredo");

        String passe2 = cookie(login(email, senha), "token_2fa");
        assertThat(api().enviar(api().json("POST", "/api/usuarios/login/codigo",
                "{\"codigo\":\"" + recuperacao.get(0) + "\"}").comCookie("token_2fa=" + passe2)).status())
                .as("código de recuperação vale uma vez só").isEqualTo(401);

        // Esqueci a senha: só o link do e-mail não basta.
        api().enviar(api().json("POST", "/api/usuarios/esqueci-senha", "{\"email\":\"" + email + "\"}"));
        ArgumentCaptor<String> link = ArgumentCaptor.forClass(String.class);
        verify(email(), timeout(5000)).enviarLinkRedefinicao(any(), link.capture());
        String tokenLink = link.getValue().substring(link.getValue().indexOf("#token=") + 7);
        Resposta verificar = api().enviar(api().json("POST", "/api/usuarios/redefinir-senha/verificar", "{\"token\":\"" + tokenLink + "\"}"));
        assertThat(corpo(verificar).get("duasEtapas").asBoolean()).isTrue();
        assertThat(api().enviar(api().json("POST", "/api/usuarios/redefinir-senha",
                "{\"token\":\"" + tokenLink + "\",\"novaSenha\":\"senha-nova-da-carla-456\"}")).status()).isEqualTo(400);
        assertThat(login(email, "senha-nova-da-carla-456").status()).isEqualTo(401);
        assertThat(api().enviar(api().json("POST", "/api/usuarios/redefinir-senha", "{\"token\":\"" + tokenLink
                + "\",\"novaSenha\":\"senha-nova-da-carla-456\",\"codigo\":\"" + recuperacao.get(1) + "\"}")).status()).isEqualTo(200);
        assertThat(corpo(login(email, "senha-nova-da-carla-456")).get("duasEtapas").asBoolean()).isTrue();
    }

    private EmailService email() {
        return email;
    }

    @Test
    void gastoLancadoOfflineReenviadoNaoDuplica() {
        String alice = token(ALICE, SENHA_ALICE), bruno = token(BRUNO, SENHA_BRUNO);
        String codigo = java.util.UUID.randomUUID().toString();
        String gasto = "{\"descricao\":\"Feira offline\",\"amount\":23.40,\"dataGasto\":\"2026-11-20\",\"tipoTransacao\":\"SAIDA\",\"tipoOrigem\":\"DINHEIRO\"}";

        Resposta primeiro = api().enviar(api().json("POST", "/api/transacoes", gasto).header("Idempotency-Key", codigo).comToken(alice));
        Resposta reenvio = api().enviar(api().json("POST", "/api/transacoes", gasto).header("Idempotency-Key", codigo).comToken(alice));
        assertThat(primeiro.status()).as(primeiro.corpo()).isEqualTo(201);
        assertThat(reenvio.status()).isEqualTo(200);
        assertThat(corpo(reenvio).get("id").asLong()).isEqualTo(corpo(primeiro).get("id").asLong());
        assertThat(primeiro.corpo()).doesNotContain(codigo, "idCliente");

        // O código é por usuário: o mesmo valor vindo do Bob não devolve o gasto da Alice.
        Resposta doBob = api().enviar(api().json("POST", "/api/transacoes", gasto).header("Idempotency-Key", codigo).comToken(bruno));
        assertThat(doBob.status()).isEqualTo(201);
        assertThat(corpo(doBob).get("id").asLong()).isNotEqualTo(corpo(primeiro).get("id").asLong());

        // Código fora do formato é ignorado (grava normalmente, sem prender reenvios).
        Resposta invalido1 = api().enviar(api().json("POST", "/api/transacoes", gasto).header("Idempotency-Key", "nao-e-uuid").comToken(alice));
        Resposta invalido2 = api().enviar(api().json("POST", "/api/transacoes", gasto).header("Idempotency-Key", "nao-e-uuid").comToken(alice));
        assertThat(invalido1.status()).isEqualTo(201);
        assertThat(invalido2.status()).isEqualTo(201);
    }

    @Test
    void trocarSenhaExigeASenhaAtual() {
        String alice = token(ALICE, SENHA_ALICE);
        Resposta r = api().enviar(api().json("PUT", "/api/usuarios/me/senha",
                "{\"senhaAtual\":\"nao-e-a-senha\",\"novaSenha\":\"outra-senha-bem-grande-123\"}").comToken(alice));
        assertThat(r.status()).isEqualTo(400);
        assertThat(login(ALICE, SENHA_ALICE).status()).isEqualTo(200);
    }

    @Test
    void arquivoDisfarcadoDePdfERecusadoSemDerrubarAApi() {
        String alice = token(ALICE, SENHA_ALICE);
        byte[] executavel = { 'M', 'Z', (byte) 0x90, 0, 3, 0, 0, 0, 4, 0, 0, 0, (byte) 0xFF, (byte) 0xFF };
        Resposta extrato = api().enviar(api().arquivo("/api/transacoes/upload/pdf", "extrato.pdf", "application/pdf",
                executavel, "origem", "CONTA_BANCARIA").comToken(alice));
        Resposta comprovante = api().enviar(api().arquivo("/api/transacoes/upload", "comprovante.pdf", "application/pdf",
                executavel).comToken(alice));
        Resposta nota = api().enviar(api().arquivo("/api/transacoes/upload/nota-fiscal", "nota.jpg", "image/jpeg",
                executavel).comToken(alice));
        for (Resposta r : new Resposta[] { extrato, comprovante, nota }) {
            assertThat(r.status()).as(r.corpo()).isEqualTo(400);
            semDetalhesInternos(r);
        }
        assertThat(api().enviar(api().get("/api/usuarios/me").comToken(alice)).status()).isEqualTo(200);
    }

    @Test
    void pdfComPaginasDemaisERecusado() throws IOException {
        byte[] pdf;
        try (PDDocument documento = new PDDocument()) {
            for (int i = 0; i < 60; i++) documento.addPage(new PDPage());
            ByteArrayOutputStream saida = new ByteArrayOutputStream();
            documento.save(saida);
            pdf = saida.toByteArray();
        }
        String alice = token(ALICE, SENHA_ALICE);
        Resposta r = api().enviar(api().arquivo("/api/transacoes/upload/pdf", "enorme.pdf", "application/pdf",
                pdf, "origem", "CONTA_BANCARIA").comToken(alice));
        assertThat(r.status()).as(r.corpo()).isEqualTo(400);
        semDetalhesInternos(r);
    }

    @Test
    void arquivoMaiorQueOLimiteNaoDerrubaAApi() {
        String alice = token(ALICE, SENHA_ALICE);
        byte[] grande = new byte[11 * 1024 * 1024];
        grande[0] = '%';
        grande[1] = 'P';
        grande[2] = 'D';
        grande[3] = 'F';
        try {
            Resposta r = api().enviar(api().arquivo("/api/transacoes/upload/pdf", "grande.pdf", "application/pdf",
                    grande, "origem", "CONTA_BANCARIA").comToken(alice));
            assertThat(r.status()).as(r.corpo()).isIn(400, 413);
            semDetalhesInternos(r);
        } catch (IllegalStateException conexaoFechada) {
            // O Tomcat pode fechar a conexão antes de ler tudo: também é recusa.
        }
        assertThat(api().enviar(api().get("/api/usuarios/me").comToken(alice)).status()).isEqualTo(200);
    }

    @Test
    void errosNuncaMostramDetalhesInternos() {
        String alice = token(ALICE, SENHA_ALICE);
        Resposta jsonQuebrado = api().enviar(api().json("POST", "/api/transacoes", "{\"descricao\":").comToken(alice));
        assertThat(jsonQuebrado.status()).isEqualTo(400);
        semDetalhesInternos(jsonQuebrado);

        Resposta idTexto = api().enviar(api().delete("/api/transacoes/nao-e-numero").comToken(alice));
        assertThat(idTexto.status()).isIn(400, 404);
        semDetalhesInternos(idTexto);

        Resposta anoTexto = api().enviar(api().get("/api/transacoes/relatorio-anual?ano=abc").comToken(alice));
        assertThat(anoTexto.status()).isEqualTo(400);
        semDetalhesInternos(anoTexto);
    }

    @Test
    void naoChamaServicosExternosNosTestes() {
        if (gemini == null || email == null || consultaCnpj == null) fail("mocks não carregados");
    }
}
