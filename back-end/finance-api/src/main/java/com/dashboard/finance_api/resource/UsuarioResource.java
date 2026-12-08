package com.dashboard.finance_api.resource;

import com.dashboard.finance_api.dto.OrcamentoDoMes;
import com.dashboard.finance_api.entity.OrcamentoMensal;
import com.dashboard.finance_api.entity.Usuario;
import com.dashboard.finance_api.repository.OrcamentoMensalRepository;
import com.dashboard.finance_api.repository.UsuarioRepository;
import com.dashboard.finance_api.service.DuasEtapasService;
import com.dashboard.finance_api.service.JwtService;
import com.dashboard.finance_api.service.SenhaService;
import com.dashboard.finance_api.service.LimiteDeEmailsService;
import com.dashboard.finance_api.service.TentativasLoginService;
import com.dashboard.finance_api.util.Mensagens;
import jakarta.annotation.PostConstruct;
import jakarta.servlet.http.HttpServletRequest;
import com.dashboard.finance_api.config.SecurityFilter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@RestController
@RequestMapping("/api/usuarios")
public class UsuarioResource {
    @Autowired
    private UsuarioRepository usuarioRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private TentativasLoginService tentativasLoginService;

    @Autowired
    private LimiteDeEmailsService limiteDeEmails;

    @Autowired
    private SenhaService senhaService;

    @Autowired
    private DuasEtapasService duasEtapas;

    private static final String COOKIE_DUAS_ETAPAS = "token_2fa";

    @Autowired
    private Mensagens mensagens;

    @Autowired
    private OrcamentoMensalRepository orcamentoRepository;

    private static final ZoneId FUSO_DO_SITE = ZoneId.of("America/Sao_Paulo");

    @Value("${app.cookie.secure}")
    private boolean cookieSecure;

    @Value("${app.front.url}")
    private String frontUrl;

    private String hashFicticio;

    @PostConstruct
    void gerarHashFicticio() {
        hashFicticio = passwordEncoder.encode(UUID.randomUUID().toString());
        // Front em HTTPS com cookie sem Secure: o login trafegaria sem criptografia.
        if (frontUrl != null && frontUrl.trim().toLowerCase().startsWith("https://") && !cookieSecure) {
            throw new IllegalStateException(
                    "FRONT_URL é HTTPS mas o cookie do login não é Secure: defina COOKIE_SECURE=true no .env.");
        }
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody Usuario loginRequest, HttpServletRequest request) {
        String loginInput = loginRequest.getEmail();
        String senha = loginRequest.getSenha();
        if (loginInput == null || loginInput.isBlank() || senha == null) {
            return ResponseEntity.badRequest().body(mensagens.get("login.informe"));
        }

        loginInput = loginInput.trim();

        List<Usuario> encontrados = usuarioRepository.findByEmailOrNome(loginInput, loginInput);
        final String digitado = loginInput;
        Optional<Usuario> usuario = encontrados.size() == 1 ? Optional.of(encontrados.get(0))
                : encontrados.stream().filter(u -> u.getEmail().equalsIgnoreCase(digitado)).findFirst();

        String ip = request.getRemoteAddr();
        String chaveLogin = usuario.map(u -> "usuario:" + u.getId()).orElse("login:" + loginInput.toLowerCase()) + "|" + ip;
        String chaveIp = "ip:" + ip;
        if (tentativasLoginService.estaBloqueado(chaveLogin) || tentativasLoginService.estaBloqueado(chaveIp)) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .body(mensagens.get("login.muitas.tentativas"));
        }

        String hash = usuario.map(Usuario::getSenha).orElse(hashFicticio);
        boolean senhaCorreta = passwordEncoder.matches(senha, hash);

        if (usuario.isPresent() && senhaCorreta) {
            tentativasLoginService.registrarSucesso(chaveLogin);
            tentativasLoginService.registrarSucesso(chaveIp);
            if (usuario.get().isTotpAtivo()) {
                // Senha certa ainda não é sessão: só um passe curto para a tela do código.
                return ResponseEntity.ok()
                        .header(HttpHeaders.SET_COOKIE, cookieDuasEtapas(jwtService.gerarTokenDuasEtapas(usuario.get()),
                                JwtService.VALIDADE_DUAS_ETAPAS).toString())
                        .body(Map.of("duasEtapas", true));
            }
            String token = jwtService.gerarToken(usuario.get());

            return ResponseEntity.ok()
                    .header(HttpHeaders.SET_COOKIE, cookieDeSessao(token, JwtService.VALIDADE).toString())
                    .body(Map.of("usuario", usuario.get()));
        }

        tentativasLoginService.registrarFalha(chaveLogin);
        tentativasLoginService.registrarFalha(chaveIp);
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(mensagens.get("login.incorreto"));
    }

    @PostMapping("/login/codigo")
    public ResponseEntity<?> loginCodigo(@RequestBody Map<String, String> payload, HttpServletRequest request,
                                         @CookieValue(name = COOKIE_DUAS_ETAPAS, required = false) String passe) {
        if (!"XMLHttpRequest".equals(request.getHeader(SecurityFilter.HEADER_ANTI_CSRF)) || passe == null) {
            return passeVencido();
        }
        var jwt = jwtService.validarTokenDuasEtapas(passe);
        Optional<Usuario> usuario = jwt == null ? Optional.empty()
                : usuarioRepository.findByEmail(jwt.getSubject()).filter(u -> jwtService.versaoValida(jwt, u) && u.isTotpAtivo());
        if (usuario.isEmpty()) return passeVencido();

        ResponseEntity<?> recusado = conferirCodigoComLimite(usuario.get(), payload.get("codigo"), HttpStatus.UNAUTHORIZED);
        if (recusado != null) return recusado;

        Usuario logado = usuarioRepository.findById(usuario.get().getId()).orElseThrow();
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cookieDeSessao(jwtService.gerarToken(logado), JwtService.VALIDADE).toString())
                .header(HttpHeaders.SET_COOKIE, cookieDuasEtapas("", Duration.ZERO).toString())
                .body(Map.of("usuario", logado, "codigosRestantes", duasEtapas.codigosRestantes(logado)));
    }

    @GetMapping("/me/duas-etapas")
    public ResponseEntity<?> estadoDuasEtapas() {
        Usuario usuario = usuarioLogado();
        return ResponseEntity.ok(Map.of("disponivel", duasEtapas.disponivel(), "ativo", usuario.isTotpAtivo(),
                "codigosRestantes", usuario.isTotpAtivo() ? duasEtapas.codigosRestantes(usuario) : 0));
    }

    @PostMapping("/me/duas-etapas/iniciar")
    public ResponseEntity<?> iniciarDuasEtapas(@RequestBody Map<String, String> payload) {
        Usuario usuario = usuarioLogado();
        ResponseEntity<?> recusado = conferirSenhaAtual(usuario, payload.get("senha"));
        if (recusado != null) return recusado;
        DuasEtapasService.Ativacao ativacao = duasEtapas.iniciarAtivacao(usuario);
        return ResponseEntity.ok(Map.of("segredo", ativacao.segredo(), "qrCode", ativacao.qrCode()));
    }

    @PostMapping("/me/duas-etapas/confirmar")
    public ResponseEntity<?> confirmarDuasEtapas(@RequestBody Map<String, String> payload) {
        Usuario usuario = usuarioLogado();
        String chave = "duas-etapas:" + usuario.getId();
        if (tentativasLoginService.estaBloqueado(chave)) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).body(mensagens.get("muitas.tentativas"));
        }
        List<String> codigos = duasEtapas.confirmarAtivacao(usuario, payload.get("codigo"));
        if (codigos == null) {
            tentativasLoginService.registrarFalha(chave);
            return ResponseEntity.badRequest().body(mensagens.get("duas.etapas.codigo.incorreto"));
        }
        tentativasLoginService.registrarSucesso(chave);
        return comSessaoRenovada(usuario, Map.of("codigosRecuperacao", codigos, "mensagem", mensagens.get("duas.etapas.ativada")));
    }

    @PostMapping("/me/duas-etapas/desativar")
    public ResponseEntity<?> desativarDuasEtapas(@RequestBody Map<String, String> payload) {
        Usuario usuario = usuarioLogado();
        ResponseEntity<?> recusado = conferirSenhaAtual(usuario, payload.get("senha"));
        if (recusado == null) recusado = conferirCodigoComLimite(usuario, payload.get("codigo"), HttpStatus.BAD_REQUEST);
        if (recusado != null) return recusado;
        duasEtapas.desativar(usuario);
        return comSessaoRenovada(usuario, Map.of("mensagem", mensagens.get("duas.etapas.desativada")));
    }

    @PostMapping("/me/duas-etapas/codigos")
    public ResponseEntity<?> novosCodigosRecuperacao(@RequestBody Map<String, String> payload) {
        Usuario usuario = usuarioLogado();
        ResponseEntity<?> recusado = conferirCodigoComLimite(usuario, payload.get("codigo"), HttpStatus.BAD_REQUEST);
        if (recusado != null) return recusado;
        return ResponseEntity.ok(Map.of("codigosRecuperacao", duasEtapas.gerarCodigosRecuperacao(usuario)));
    }

    @PostMapping("/logout")
    public ResponseEntity<?> logout() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof Usuario logado) {
            usuarioRepository.findById(logado.getId()).ifPresent(usuario -> {
                usuario.setVersaoToken(usuario.getVersaoToken() + 1);
                usuarioRepository.save(usuario);
            });
        }
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, cookieDeSessao("", Duration.ZERO).toString())
                .build();
    }

    @GetMapping("/me")
    public ResponseEntity<Usuario> me() {
        return ResponseEntity.ok(usuarioLogado());
    }

    @GetMapping("/me/orcamentos")
    public ResponseEntity<List<OrcamentoDoMes>> orcamentos() {
        return ResponseEntity.ok(listarOrcamentos(usuarioLogado()));
    }

    @PutMapping("/me/orcamento")
    public ResponseEntity<?> definirOrcamento(@RequestBody Map<String, Object> payload) {
        Object valorObj = payload.get("valor");
        BigDecimal valor = null;
        if (valorObj != null && !valorObj.toString().isBlank()) {
            try {
                valor = new BigDecimal(valorObj.toString());
            } catch (NumberFormatException e) {
                return ResponseEntity.badRequest().body(mensagens.get("valor.invalido"));
            }
            if (valor.signum() < 0 || valor.compareTo(new BigDecimal("99999999.99")) > 0) {
                return ResponseEntity.badRequest().body(mensagens.get("valor.invalido"));
            }
        }

        Usuario usuario = usuarioLogado();
        String mesAtual = YearMonth.now(FUSO_DO_SITE).toString();
        OrcamentoMensal orcamento = orcamentoRepository.findByUsuarioAndMes(usuario, mesAtual)
                .orElseGet(() -> new OrcamentoMensal(usuario, mesAtual));
        orcamento.setValor(valor);
        orcamentoRepository.save(orcamento);
        return ResponseEntity.ok(listarOrcamentos(usuario));
    }

    private List<OrcamentoDoMes> listarOrcamentos(Usuario usuario) {
        return orcamentoRepository.findByUsuarioOrderByMesAsc(usuario).stream()
                .map(o -> new OrcamentoDoMes(o.getMes(), o.getValor()))
                .toList();
    }

    // Resposta sempre igual, exista ou não o e-mail, para não revelar quem está cadastrado.
    @PostMapping("/esqueci-senha")
    public ResponseEntity<?> esqueciSenha(@RequestBody Map<String, String> payload) {
        String email = payload.get("email");
        if (email == null || email.isBlank() || email.length() > 100) {
            return ResponseEntity.badRequest().body(mensagens.get("email.informe"));
        }

        switch (limiteDeEmails.pedirLink(email)) {
            case AGUARDE -> {
                return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                        .body(mensagens.get("esqueci.aguarde", LimiteDeEmailsService.INTERVALO_MINIMO.toMinutes()));
            }
            case LIMITE_DO_DIA -> {
                return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                        .body(mensagens.get("esqueci.limite.dia"));
            }
            case LIBERADO -> { }
        }

        senhaService.solicitarRedefinicao(email);
        return ResponseEntity.ok(Map.of("mensagem",
                mensagens.get("esqueci.resposta")));
    }

    @PostMapping("/redefinir-senha/verificar")
    public ResponseEntity<?> verificarLink(@RequestBody Map<String, String> payload, HttpServletRequest request) {
        // Mesma chave da redefinição: conferir link não vira um caminho extra para chutar tokens.
        String chaveIp = "redefinir-ip:" + request.getRemoteAddr();
        if (tentativasLoginService.estaBloqueado(chaveIp)) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .body(mensagens.get("muitas.tentativas"));
        }
        Optional<Usuario> dono = senhaService.usuarioDoLink(payload.get("token"));
        if (dono.isEmpty()) tentativasLoginService.registrarFalha(chaveIp);
        return ResponseEntity.ok(Map.of("valido", dono.isPresent(), "duasEtapas", dono.map(Usuario::isTotpAtivo).orElse(false)));
    }

    @PostMapping("/redefinir-senha")
    public ResponseEntity<?> redefinirSenha(@RequestBody Map<String, String> payload, HttpServletRequest request) {
        String chaveIp = "redefinir-ip:" + request.getRemoteAddr();
        if (tentativasLoginService.estaBloqueado(chaveIp)) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .body(mensagens.get("muitas.tentativas"));
        }

        String novaSenha = payload.get("novaSenha");
        senhaService.validarForca(novaSenha);

        // Com a verificação ligada, o link do e-mail sozinho não basta: quem invadir o e-mail para aqui.
        Optional<Usuario> dono = senhaService.usuarioDoLink(payload.get("token"));
        if (dono.isPresent() && dono.get().isTotpAtivo()) {
            ResponseEntity<?> recusado = conferirCodigoComLimite(dono.get(), payload.get("codigo"), HttpStatus.BAD_REQUEST);
            if (recusado != null) return recusado;
        }

        if (!senhaService.redefinirComToken(payload.get("token"), novaSenha)) {
            tentativasLoginService.registrarFalha(chaveIp);
            return ResponseEntity.badRequest()
                    .body(mensagens.get("senha.link.invalido"));
        }
        tentativasLoginService.registrarSucesso(chaveIp);
        return ResponseEntity.ok(Map.of("mensagem", mensagens.get("senha.redefinida")));
    }

    @PutMapping("/me/senha")
    public ResponseEntity<?> alterarSenha(@RequestBody Map<String, String> payload) {
        Usuario usuario = usuarioLogado();
        String chave = "senha-atual:" + usuario.getId();
        if (tentativasLoginService.estaBloqueado(chave)) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .body(mensagens.get("muitas.tentativas"));
        }

        if (!senhaService.senhaConfere(usuario, payload.get("senhaAtual"))) {
            tentativasLoginService.registrarFalha(chave);
            return ResponseEntity.badRequest().body(mensagens.get("senha.atual.incorreta"));
        }
        tentativasLoginService.registrarSucesso(chave);

        String novaSenha = payload.get("novaSenha");
        senhaService.validarForca(novaSenha);
        if (senhaService.senhaConfere(usuario, novaSenha)) {
            return ResponseEntity.badRequest().body(mensagens.get("senha.igual.atual"));
        }

        Usuario atualizado = senhaService.definirSenha(usuario, novaSenha);

        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cookieDeSessao(jwtService.gerarToken(atualizado), JwtService.VALIDADE).toString())
                .body(Map.of("mensagem", mensagens.get("senha.alterada")));
    }

    private Usuario usuarioLogado() {
        Usuario autenticado = (Usuario) SecurityContextHolder.getContext().getAuthentication().getPrincipal();
        return usuarioRepository.findById(autenticado.getId()).orElseThrow();
    }

    private ResponseEntity<?> conferirSenhaAtual(Usuario usuario, String senha) {
        String chave = "senha-atual:" + usuario.getId();
        if (tentativasLoginService.estaBloqueado(chave)) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).body(mensagens.get("muitas.tentativas"));
        }
        if (!senhaService.senhaConfere(usuario, senha)) {
            tentativasLoginService.registrarFalha(chave);
            return ResponseEntity.badRequest().body(mensagens.get("senha.atual.incorreta"));
        }
        tentativasLoginService.registrarSucesso(chave);
        return null;
    }

    // Uma chave por usuário para login, perfil e redefinição: trocar de tela não dá tentativas extras.
    private ResponseEntity<?> conferirCodigoComLimite(Usuario usuario, String codigo, HttpStatus statusErro) {
        String chave = "duas-etapas:" + usuario.getId();
        if (tentativasLoginService.estaBloqueado(chave)) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).body(mensagens.get("muitas.tentativas"));
        }
        if (!duasEtapas.conferirCodigo(usuario, codigo)) {
            tentativasLoginService.registrarFalha(chave);
            return ResponseEntity.status(statusErro).body(mensagens.get("duas.etapas.codigo.incorreto"));
        }
        tentativasLoginService.registrarSucesso(chave);
        return null;
    }

    private ResponseEntity<?> passeVencido() {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .header(HttpHeaders.SET_COOKIE, cookieDuasEtapas("", Duration.ZERO).toString())
                .body(mensagens.get("duas.etapas.passe.vencido"));
    }

    // Ligar/desligar muda a versão do token (desconecta os outros aparelhos); este aparelho ganha uma sessão nova.
    private ResponseEntity<?> comSessaoRenovada(Usuario usuario, Map<String, ?> corpo) {
        Usuario atualizado = usuarioRepository.findById(usuario.getId()).orElseThrow();
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cookieDeSessao(jwtService.gerarToken(atualizado), JwtService.VALIDADE).toString())
                .body(corpo);
    }

    private ResponseCookie cookieDuasEtapas(String valor, Duration validade) {
        return ResponseCookie.from(COOKIE_DUAS_ETAPAS, valor)
                .httpOnly(true)
                .secure(cookieSecure)
                .sameSite("Strict")
                .path("/api/usuarios/login")
                .maxAge(validade)
                .build();
    }

    private ResponseCookie cookieDeSessao(String valor, Duration validade) {
        return ResponseCookie.from(SecurityFilter.COOKIE_TOKEN, valor)
                .httpOnly(true)
                .secure(cookieSecure)
                .sameSite("Strict")
                .path("/api")
                .maxAge(validade)
                .build();
    }
}
