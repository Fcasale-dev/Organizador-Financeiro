package com.dashboard.finance_api.config;

import com.dashboard.finance_api.entity.Usuario;
import com.dashboard.finance_api.repository.UsuarioRepository;
import com.dashboard.finance_api.util.Mensagens;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Component
public class DatabaseSeeder implements CommandLineRunner {
    @Autowired
    private UsuarioRepository usuarioRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Value("${app.default.user1.nome}")
    private String user1Nome;

    @Value("${app.default.user1.email}")
    private String user1Email;

    @Value("${app.default.user1.senha}")
    private String user1Senha;

    @Value("${app.default.user2.nome}")
    private String user2Nome;

    @Value("${app.default.user2.email}")
    private String user2Email;

    @Value("${app.default.user2.senha}")
    private String user2Senha;

    @Value("${app.default.user1.idioma}")
    private String user1Idioma;

    @Value("${app.default.user2.idioma}")
    private String user2Idioma;

    @Override
    public void run(String... args) throws Exception {
        if (usuarioRepository.count() == 0) {
            Usuario u1 = new Usuario();
            u1.setNome(user1Nome);
            u1.setEmail(user1Email);
            u1.setSenha(passwordEncoder.encode(user1Senha));
            u1.setIdioma(idiomaOuPadrao(user1Idioma));
            usuarioRepository.save(u1);

            Usuario u2 = new Usuario();
            u2.setNome(user2Nome);
            u2.setEmail(user2Email);
            u2.setSenha(passwordEncoder.encode(user2Senha));
            u2.setIdioma(idiomaOuPadrao(user2Idioma));
            usuarioRepository.save(u2);
        }
    }

    private String idiomaOuPadrao(String idioma) {
        String valor = idioma == null ? "" : idioma.trim().replace("'", "").replace("\"", "").toLowerCase();
        if (valor.equals("en") || valor.startsWith("en-") || valor.startsWith("en_")) return Mensagens.INGLES;
        if (!valor.isEmpty() && !valor.startsWith("pt")) {
            System.err.println("Idioma desconhecido no .env (" + idioma + "): usando " + Mensagens.PORTUGUES);
        }
        return Mensagens.PORTUGUES;
    }
}
