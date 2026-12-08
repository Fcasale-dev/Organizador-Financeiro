package com.dashboard.finance_api.service;

import com.dashboard.finance_api.entity.Usuario;
import com.dashboard.finance_api.util.Mensagens;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;

@Service
public class EmailService {
    @Autowired
    private JavaMailSender mailSender;

    @Autowired
    private Mensagens mensagens;

    @Autowired
    private LimiteDeEmailsService limite;

    @Value("${spring.mail.username:}")
    private String usuarioSmtp;

    @Value("${app.mail.remetente:}")
    private String remetente;

    private static final ZoneId BRASILIA = ZoneId.of("America/Sao_Paulo");
    private static final DateTimeFormatter DATA_HORA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    @Async
    public void enviarLinkRedefinicao(Usuario usuario, String link) {
        enviar(usuario, "email.redefinicao.assunto", mensagens.doUsuario(usuario, "email.redefinicao.corpo",
                usuario.getNome(), link, SenhaService.VALIDADE_LINK.toMinutes()), "link de redefinição");
    }

    @Async
    public void enviarAvisoSenhaAlterada(Usuario usuario) {
        String quando = ZonedDateTime.now(BRASILIA).format(DATA_HORA);
        enviar(usuario, "email.senha.alterada.assunto", mensagens.doUsuario(usuario, "email.senha.alterada.corpo",
                usuario.getNome(), quando), "aviso de senha alterada");
    }

    private void enviar(Usuario usuario, String chaveAssunto, String corpo, String oQue) {
        if (usuarioSmtp.isBlank()) {
            System.err.println("E-mail não configurado (MAIL_USERNAME vazio): " + oQue + " não enviado.");
            return;
        }
        if (!limite.podeEnviar()) {
            System.err.println("Limite diário de e-mails atingido: " + oQue + " não enviado.");
            return;
        }

        SimpleMailMessage mensagem = new SimpleMailMessage();
        mensagem.setFrom(remetente.isBlank() ? usuarioSmtp : remetente);
        mensagem.setTo(usuario.getEmail());
        mensagem.setSubject(mensagens.doUsuario(usuario, chaveAssunto));
        mensagem.setText(corpo);

        try {
            mailSender.send(mensagem);
            System.out.println("E-mail enviado: " + oQue + ".");
        } catch (Exception e) {
            System.err.println("Falha ao enviar e-mail (" + oQue + "): " + e.getClass().getSimpleName());
        }
    }
}
