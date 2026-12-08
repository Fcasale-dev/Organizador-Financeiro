const token = new URLSearchParams(window.location.hash.slice(1)).get('token');
// Tira o token da barra de endereço para não ficar no histórico.
history.replaceState(null, '', window.location.pathname);

const formRedefinir = document.getElementById('form-redefinir');
const caixaMensagem = document.getElementById('mensagem');

function mostrarMensagem(texto, tipo) {
    caixaMensagem.textContent = texto;
    caixaMensagem.className = `mensagem-form mensagem-${tipo}`;
    caixaMensagem.hidden = false;
}

function bloquearFormulario() {
    formRedefinir.querySelectorAll('input, button').forEach(campo => campo.disabled = true);
}

async function conferirLink() {
    try {
        const response = await apiFetch('/api/usuarios/redefinir-senha/verificar', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ token })
        });
        if (response.status === 429) {
            mostrarMensagem(await response.text(), 'erro');
            bloquearFormulario();
            return;
        }
        if (!response.ok) return;
        const { valido, duasEtapas } = await response.json();
        if (!valido) {
            mostrarMensagem(t('redefinir.link_invalido'), 'erro');
            bloquearFormulario();
        } else if (duasEtapas) {
            document.getElementById('grupo-codigo').hidden = false;
            document.getElementById('codigo').required = true;
        }
    } catch (erro) {
        // Sem conexão agora: o envio confere o link de novo.
    }
}

if (!token) {
    mostrarMensagem(t('redefinir.link_incompleto'), 'erro');
    bloquearFormulario();
} else {
    conferirLink();
}

formRedefinir.addEventListener('submit', async (e) => {
    e.preventDefault();
    const novaSenha = document.getElementById('nova-senha').value;
    if (novaSenha !== document.getElementById('confirmar-senha').value) {
        mostrarMensagem(t('redefinir.diferentes'), 'erro');
        return;
    }

    const botao = formRedefinir.querySelector('button');
    botao.disabled = true;
    try {
        const response = await apiFetch('/api/usuarios/redefinir-senha', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ token, novaSenha, codigo: document.getElementById('codigo').value })
        });

        if (response.ok) {
            mostrarMensagem(t('redefinir.sucesso'), 'sucesso');
            formRedefinir.reset();
            setTimeout(() => window.location.href = 'login.html', 2500);
            return;
        }
        mostrarMensagem(await response.text(), 'erro');
    } catch (erro) {
        mostrarMensagem(t('comum.sem_conexao'), 'erro');
    }
    botao.disabled = false;
});
