package com.dashboard.finance_api.config;

import com.dashboard.finance_api.util.ErroNegocio;
import com.dashboard.finance_api.util.Mensagens;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class TratadorDeErros {
    @Autowired
    private Mensagens mensagens;

    @ExceptionHandler(ErroNegocio.class)
    public ResponseEntity<String> erroDeNegocio(ErroNegocio erro) {
        return ResponseEntity.badRequest().body(mensagens.get(erro));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<String> dadosInvalidos(MethodArgumentNotValidException erro) {
        return ResponseEntity.badRequest().body(mensagens.get("dados.invalidos"));
    }
}
