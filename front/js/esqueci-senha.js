const formEsqueci = document.getElementById('form-esqueci');
const caixaMensagem = document.getElementById('mensagem');

function mostrarMensagem(texto, tipo) {
    caixaMensagem.textContent = texto;
    caixaMensagem.className = `mensagem-form mensagem-${tipo}`;
    caixaMensagem.hidden = false;
}

formEsqueci.addEventListener('submit', async (e) => {
    e.preventDefault();
    const botao = formEsqueci.querySelector('button');
    botao.disabled = true;

    try {
        const response = await apiFetch('/api/usuarios/esqueci-senha', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ email: document.getElementById('email').value })
        });

        if (response.ok) {
            const { mensagem } = await response.json();
            mostrarMensagem(mensagem + ' ' + t('esqueci.confira_spam'), 'sucesso');
            formEsqueci.reset();
        } else {
            mostrarMensagem(await response.text(), 'erro');
        }
    } catch (erro) {
        mostrarMensagem(t('comum.sem_conexao'), 'erro');
    } finally {
        botao.disabled = false;
    }
});
