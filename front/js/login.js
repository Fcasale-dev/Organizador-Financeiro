const loginForm = document.querySelector('.login-form');

localStorage.removeItem('usuario');
localStorage.removeItem('token');
copiaOffline.apagarTudo().catch(() => {});
apiFetch('/api/usuarios/logout', { method: 'POST' }).catch(() => {});

function mostrarMensagemErro(mensagem) {
    let caixaErro = document.getElementById('login-error-message');
    if (!caixaErro) {
        caixaErro = document.createElement('div');
        caixaErro.id = 'login-error-message';
        caixaErro.style.color = '#e63946';
        caixaErro.style.fontSize = '14px';
        caixaErro.style.marginBottom = '15px';
        caixaErro.style.textAlign = 'center';
        caixaErro.style.fontWeight = '500';
        loginForm.insertBefore(caixaErro, loginForm.firstChild);
    }
    caixaErro.textContent = mensagem;
}

function entrar(usuario) {
    localStorage.setItem('usuario', JSON.stringify(usuario));
    localStorage.setItem('idioma', usuario.idioma || 'pt-BR');
    window.location.replace('dashboard.html');
}

const formCodigo = document.getElementById('form-codigo');

function mostrarErroCodigo(texto) {
    const caixa = document.getElementById('mensagem-codigo');
    caixa.textContent = texto;
    caixa.className = 'mensagem-form mensagem-erro';
    caixa.hidden = false;
}

function pedirCodigo() {
    loginForm.hidden = true;
    document.querySelector('.login-header p').textContent = t('login.codigo_instrucao');
    formCodigo.hidden = false;
    document.getElementById('codigo').focus();
}

formCodigo?.addEventListener('submit', async (e) => {
    e.preventDefault();
    const botao = formCodigo.querySelector('button');
    botao.disabled = true;
    try {
        const response = await apiFetch('/api/usuarios/login/codigo', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ codigo: document.getElementById('codigo').value })
        });
        if (response.ok) {
            const data = await response.json();
            if (data.codigosRestantes <= 2) sessionStorage.setItem('avisoCodigosRecuperacao', String(data.codigosRestantes));
            entrar(data.usuario);
            return;
        }
        mostrarErroCodigo(await response.text());
        document.getElementById('codigo').select();
    } catch (erro) {
        mostrarErroCodigo(t('comum.sem_conexao'));
    }
    botao.disabled = false;
});

if (loginForm) {
    loginForm.addEventListener('submit', async (e) => {
        e.preventDefault();

        const btnLogin = document.querySelector('.btn-login');
        const textoOriginal = btnLogin.textContent;

        btnLogin.textContent = t('login.entrando');
        btnLogin.disabled = true;

        const email = document.getElementById('email').value;
        const senha = document.getElementById('password').value;

        try {
            const response = await apiFetch('/api/usuarios/login', {
                method: 'POST',
                headers: {
                    'Content-Type': 'application/json'
                },
                body: JSON.stringify({ email, senha })
            });

            if (response.ok) {
                const data = await response.json();
                if (data.duasEtapas) {
                    pedirCodigo();
                    return;
                }
                entrar(data.usuario);
            } else if (response.status === 429) {
                mostrarMensagemErro(t('login.muitas_tentativas'));
                btnLogin.textContent = textoOriginal;
                btnLogin.disabled = false;
            } else {
                mostrarMensagemErro(t('login.incorreto'));
                btnLogin.textContent = textoOriginal;
                btnLogin.disabled = false;
            }
        } catch (error) {
            mostrarMensagemErro(t('comum.sem_conexao'));
            btnLogin.textContent = textoOriginal;
            btnLogin.disabled = false;
        }
    });
}
