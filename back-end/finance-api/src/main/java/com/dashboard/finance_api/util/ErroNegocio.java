package com.dashboard.finance_api.util;

public class ErroNegocio extends RuntimeException {
    private final String chave;
    private final transient Object[] argumentos;

    public ErroNegocio(String chave, Object... argumentos) {
        super(chave);
        this.chave = chave;
        this.argumentos = argumentos;
    }

    public String getChave() {
        return chave;
    }

    public Object[] getArgumentos() {
        return argumentos;
    }
}
