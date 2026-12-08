function escaparHtml(valor) {
    return String(valor ?? '')
        .replace(/&/g, '&amp;')
        .replace(/</g, '&lt;')
        .replace(/>/g, '&gt;')
        .replace(/"/g, '&quot;')
        .replace(/'/g, '&#39;');
}

function mostrarAviso(mensagem, tipo = 'info') {
    let area = document.getElementById('area-avisos');
    if (!area) {
        area = document.createElement('div');
        area.id = 'area-avisos';
        area.setAttribute('role', 'status');
        area.setAttribute('aria-live', 'polite');
        document.body.appendChild(area);
    }

    const icones = { info: 'ℹ️', sucesso: '✅', erro: '⚠️', alerta: '⚠️' };
    const aviso = document.createElement('div');
    aviso.className = `aviso aviso-${tipo}`;
    aviso.innerHTML = `
        <span class="aviso-icone">${icones[tipo] || icones.info}</span>
        <span class="aviso-texto"></span>
        <button type="button" class="aviso-fechar" aria-label="${t('aviso.fechar')}">×</button>
    `;
    aviso.querySelector('.aviso-texto').textContent = mensagem;

    const fechar = () => {
        aviso.classList.add('saindo');
        setTimeout(() => aviso.remove(), 200);
    };
    aviso.querySelector('.aviso-fechar').addEventListener('click', fechar);

    setTimeout(fechar, tipo === 'alerta' ? 12000 : 4500);

    area.appendChild(aviso);
}

function mostrarErro(mensagem, titulo = t('erro.titulo')) {
    return abrirDialogo({ tipo: 'erro', titulo, mensagem, botoes: [{ texto: t('comum.ok'), valor: true, principal: true }] });
}

function confirmarAcao(mensagem, textoConfirmar = t('comum.confirmar'), titulo = t('confirmar.titulo')) {
    return abrirDialogo({
        tipo: 'perigo', titulo, mensagem,
        botoes: [
            { texto: t('comum.cancelar'), valor: false },
            { texto: textoConfirmar, valor: true, principal: true }
        ]
    });
}

function perguntar(mensagem, textoSim, textoNao, titulo) {
    return abrirDialogo({
        tipo: 'pergunta', titulo, mensagem,
        botoes: [
            { texto: textoNao, valor: false },
            { texto: textoSim, valor: true, principal: true }
        ]
    });
}

function abrirDialogo({ tipo, titulo, mensagem, botoes }) {
    return new Promise(resolve => {
        const fundo = document.createElement('div');
        fundo.className = 'dialogo-overlay';
        fundo.innerHTML = `
            <div class="dialogo dialogo-${tipo}" role="alertdialog" aria-modal="true" aria-labelledby="dialogo-titulo" aria-describedby="dialogo-texto">
                <div class="dialogo-icone" aria-hidden="true">${tipo === 'pergunta' ? '?' : '!'}</div>
                <h2 id="dialogo-titulo"></h2>
                <p id="dialogo-texto"></p>
                <div class="dialogo-acoes"></div>
            </div>`;

        // textContent: mensagem da API nunca vira HTML.
        fundo.querySelector('#dialogo-titulo').textContent = titulo;
        fundo.querySelector('#dialogo-texto').textContent = mensagem;

        const focoAnterior = document.activeElement;
        const fechar = (valor) => {
            document.removeEventListener('keydown', teclado);
            fundo.remove();
            if (focoAnterior && focoAnterior.focus) focoAnterior.focus();
            resolve(valor);
        };
        const teclado = (e) => { if (e.key === 'Escape') fechar(false); };

        const acoes = fundo.querySelector('.dialogo-acoes');
        botoes.forEach(botao => {
            const el = document.createElement('button');
            el.type = 'button';
            el.className = botao.principal ? 'dialogo-botao dialogo-botao-principal' : 'dialogo-botao';
            el.textContent = botao.texto;
            el.addEventListener('click', () => fechar(botao.valor));
            acoes.appendChild(el);
        });

        fundo.addEventListener('click', (e) => { if (e.target === fundo) fechar(false); });
        document.addEventListener('keydown', teclado);
        document.body.appendChild(fundo);

        (tipo === 'perigo' ? acoes.querySelector('.dialogo-botao') : acoes.querySelector('.dialogo-botao-principal')).focus();
    });
}

function corSegura(cor) {
    return /^#[0-9A-Fa-f]{6}$/.test(cor || '') ? cor : '#888888';
}

function corTextoSobre(fundo) {
    const canal = i => {
        const c = parseInt(corSegura(fundo).slice(i, i + 2), 16) / 255;
        return c <= 0.03928 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4;
    };
    const luminancia = 0.2126 * canal(1) + 0.7152 * canal(3) + 0.0722 * canal(5);
    const ESCURO = 0.0039;
    const contrasteBranco = 1.05 / (luminancia + 0.05);
    const contrasteEscuro = (luminancia + 0.05) / (ESCURO + 0.05);
    return contrasteBranco >= contrasteEscuro ? '#ffffff' : '#0b0d0f';
}

function lerValorBR(texto, formato = 'pt') {
    let v = String(texto ?? '').replace(/\s|R\$/g, '');
    if (!v) return NaN;
    if (formato === 'en') {
        if (v.includes(',') && !/^\d{1,3}(,\d{3})+(\.\d*)?$/.test(v)) return NaN;
        v = v.replace(/,/g, '');
    } else if (v.includes(',')) {
        v = v.replace(/\./g, '').replace(',', '.');
    } else if (/^\d{1,3}(\.\d{3})+$/.test(v)) {
        v = v.replace(/\./g, '');
    }
    return /^\d+(\.\d*)?$/.test(v) ? Number(v) : NaN;
}

function mascararValorBR(campo) {
    campo.addEventListener('input', evento => {
        let texto = campo.value;
        let cursor = campo.selectionStart ?? texto.length;
        if (evento.data === '.' && !texto.slice(0, cursor - 1).includes(',') && !texto.slice(cursor).includes(',')) {
            texto = texto.slice(0, cursor - 1) + ',' + texto.slice(cursor);
        }
        if (/^\d+\.\d{1,2}$/.test(texto.trim())) texto = texto.trim().replace('.', ',');

        let significativos = texto.slice(0, cursor).replace(/[^\d,]/g, '').length;
        const limpo = texto.replace(/[^\d,]/g, '');
        const virgula = limpo.indexOf(',');
        let inteiro = virgula === -1 ? limpo : limpo.slice(0, virgula);
        const decimais = virgula === -1 ? null : limpo.slice(virgula + 1).replace(/,/g, '').slice(0, 2);
        inteiro = inteiro.replace(/^0+(?=\d)/, '');
        if (inteiro === '' && decimais !== null) { inteiro = '0'; significativos++; }

        const novo = inteiro.replace(/\B(?=(\d{3})+(?!\d))/g, '.') + (decimais === null ? '' : `,${decimais}`);
        if (novo === campo.value) return;
        campo.value = novo;
        let pos = 0;
        for (let vistos = 0; pos < novo.length && vistos < significativos; pos++) {
            if (/[\d,]/.test(novo[pos])) vistos++;
        }
        campo.setSelectionRange(pos, pos);
    });
}

const ICONE_LAPIS = '<svg viewBox="0 0 24 24" width="14" height="14" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M12 20h9"/><path d="M16.5 3.5a2.1 2.1 0 0 1 3 3L7 19l-4 1 1-4Z"/></svg>';
const ICONE_LIXEIRA = '<svg viewBox="0 0 24 24" width="14" height="14" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M3 6h18"/><path d="M8 6V4h8v2"/><path d="M19 6l-1 14H6L5 6"/><path d="M10 11v5M14 11v5"/></svg>';

function mostrarComVerMais(lista, itensHtml, visiveis = 5) {
    lista.innerHTML = itensHtml.join('');
    const itens = [...lista.children];
    if (itens.length <= visiveis) return;

    const extras = itens.slice(visiveis);
    const botao = document.createElement('button');
    botao.type = 'button';
    botao.className = 'btn-ver-mais';
    let aberto = false;
    const atualizar = () => {
        extras.forEach(item => { item.hidden = !aberto; });
        botao.textContent = aberto ? t('comum.ver_menos') : t('comum.ver_mais', { qtd: extras.length });
        botao.setAttribute('aria-expanded', String(aberto));
    };
    botao.addEventListener('click', () => { aberto = !aberto; atualizar(); });
    atualizar();
    lista.appendChild(botao);
}

async function comBotaoOcupado(botao, acao) {
    if (botao && botao.disabled) return;
    if (botao) botao.disabled = true;
    try {
        await acao();
    } catch (erro) {
        console.error('Erro de rede:', erro);
        mostrarErro(t('comum.sem_conexao'));
    } finally {
        if (botao) botao.disabled = false;
    }
}

function textoPeriodo(inicio, fim) {
    if (!inicio) return '';
    const [ai, mi, di] = inicio.split('-');
    const [af, mf, df] = (fim || inicio).split('-');
    if (inicio === fim || !fim) return `${di}/${mi}/${ai}`;
    if (ai === af) return t('up.periodo', { de: `${di}/${mi}`, ate: `${df}/${mf}/${af}` });
    return t('up.periodo', { de: `${di}/${mi}/${ai}`, ate: `${df}/${mf}/${af}` });
}

function botaoApagarUpload(upload) {
    return `<button type="button" class="btn-apagar-upload" data-apagar-upload="${upload.id}"
                title="${t('up.apagar')}" aria-label="${escaparHtml(t('up.apagar_arquivo', { arquivo: upload.nomeArquivo }))}">
                <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><polyline points="3 6 5 6 21 6"></polyline><path d="M19 6l-1 14a2 2 0 0 1-2 2H8a2 2 0 0 1-2-2L5 6"></path><path d="M10 11v6"></path><path d="M14 11v6"></path><path d="M9 6V4a1 1 0 0 1 1-1h4a1 1 0 0 1 1 1v2"></path></svg>
            </button>`;
}

async function apagarUpload(upload) {
    const periodo = upload.inicio ? textoPeriodo(upload.inicio, upload.fim) : '';
    const mensagem = t(periodo ? 'up.confirmar_apagar_periodo' : 'up.confirmar_apagar', {
        arquivo: upload.nomeArquivo,
        qtd: tQuantidade(upload.quantidadeTransacoes, 'comum.transacao', 'comum.transacoes'),
        periodo
    });
    if (!await confirmarAcao(mensagem, t('tr.botao_apagar_upload'))) return null;

    const response = await apiFetch(`/api/transacoes/importacoes/${upload.id}`, { method: 'DELETE' });
    if (!response.ok) {
        mostrarErro(t('tr.erro_apagar_upload'));
        return null;
    }
    const resultado = await response.json();
    mostrarAviso(tQuantidade(resultado.apagadas, 'tr.upload_apagado_um', 'tr.upload_apagado_varios'), 'sucesso');
    await avisarReenvio(resultado.reenviar);
    return resultado;
}

function avisarReenvio(reenviar) {
    if (!reenviar || reenviar.length === 0) return Promise.resolve();
    return abrirDialogo({
        tipo: 'erro',
        titulo: t('up.reenviar_titulo'),
        mensagem: t('up.reenviar_texto', { arquivos: reenviar.map(nome => `• ${nome}`).join('\n') }),
        botoes: [{ texto: t('comum.ok'), valor: true, principal: true }]
    });
}

function ehPagamentoDeFaturaNaConta(transacao) {
    if (transacao.tipoOrigem === 'CARTAO_CREDITO' || transacao.tipoTransacao !== 'SAIDA') return false;
    const desc = (transacao.descricao || '').toUpperCase();
    return /\bFATURA\b/.test(desc) || /CART[AÃ]O\s+(DE\s+)?CR[EÉ]D/.test(desc);
}

function ehEstornoDeCartao(transacao) {
    return transacao.tipoOrigem === 'CARTAO_CREDITO' && transacao.tipoTransacao === 'ENTRADA';
}

function valorDoGasto(transacao) {
    return ehEstornoDeCartao(transacao) ? -Number(transacao.amount) : Number(transacao.amount);
}

function mesesComFaturaImportada(transacoes) {
    return new Set(transacoes
        .filter(t => t.tipoOrigem === 'CARTAO_CREDITO' && t.status !== 'PENDENTE')
        .map(t => t.dataGasto.slice(0, 7)));
}

function ehFaturaDuplicada(transacao, mesesComFatura) {
    return ehPagamentoDeFaturaNaConta(transacao) && mesesComFatura.has(transacao.dataGasto.slice(0, 7));
}

function ehNotaJaPaga(transacao) {
    return transacao.pagamentoId != null;
}

function ehReembolsoLigado(transacao) {
    return transacao.estornoDe != null;
}

function comprasReembolsadas(transacoes) {
    return new Set(transacoes.filter(ehReembolsoLigado).map(t => t.estornoDe));
}

function foraDosTotais(transacao, reembolsadas) {
    return ehNotaJaPaga(transacao) || ehReembolsoLigado(transacao) || reembolsadas.has(transacao.id);
}

function semFaturaDuplicada(transacoes) {
    const meses = mesesComFaturaImportada(transacoes);
    const reembolsadas = comprasReembolsadas(transacoes);
    return transacoes.filter(t => !ehFaturaDuplicada(t, meses) && !foraDosTotais(t, reembolsadas));
}

if (!localStorage.getItem('usuario')) {
    window.location.replace('login.html');
}

document.addEventListener("DOMContentLoaded", function() {
    let currentPage = window.location.pathname.split("/").pop();

    if (currentPage === "" || currentPage === "index.html") {
        currentPage = "dashboard.html";
    }

    const navItems = document.querySelectorAll('.nav-menu .nav-item');

    navItems.forEach(item => {
        item.classList.remove('active');

        if (item.getAttribute('href') === currentPage) {
            item.classList.add('active');
        }
    });

    const activeItem = document.querySelector('.nav-item.active');
    if (activeItem) {
        activeItem.scrollIntoView({
            behavior: 'auto',
            block: 'nearest',
            inline: 'center'
        });
    }

    const userMenuBtn = document.getElementById('userMenuBtn');

    if (userMenuBtn) {
        const userMenuContainer = userMenuBtn.parentElement;

        userMenuBtn.addEventListener('click', (e) => {
            e.stopPropagation();
            userMenuContainer.classList.toggle('active');
        });

        document.addEventListener('click', () => {
            userMenuContainer.classList.remove('active');
        });
    }

    const chavesDoMenu = {
        'dashboard.html': 'menu.dashboard',
        'categories.html': 'menu.categorias',
        'transactions.html': 'menu.transacoes',
        'analytics.html': 'menu.analytics',
        'reports.html': 'menu.relatorios',
        'upload.html': 'menu.importar',
        'scan-notes.html': 'menu.escanear'
    };
    document.querySelectorAll('.nav-menu .nav-item').forEach(item => {
        const chave = chavesDoMenu[item.getAttribute('href')];
        if (chave) item.textContent = t(chave);
    });
    const textoSair = [...(document.querySelector('.user-dropdown .logout-button')?.childNodes || [])]
        .find(no => no.nodeType === Node.TEXT_NODE && no.textContent.trim());
    if (textoSair) textoSair.textContent = ` ${t('menu.sair')}`;

    const botaoSair = document.querySelector('.user-dropdown .logout-button');
    if (botaoSair) {
        const itemSenha = document.createElement('a');
        itemSenha.href = '#';
        itemSenha.className = 'dropdown-item';
        itemSenha.innerHTML = `
            <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><rect x="3" y="11" width="18" height="11" rx="2" ry="2"></rect><path d="M7 11V7a5 5 0 0 1 10 0v4"></path></svg>
            ${t('menu.alterar_senha')}`;
        itemSenha.addEventListener('click', (e) => {
            e.preventDefault();
            abrirModalSenha();
        });
        botaoSair.before(itemSenha);

        const itemDuasEtapas = document.createElement('a');
        itemDuasEtapas.href = '#';
        itemDuasEtapas.className = 'dropdown-item';
        itemDuasEtapas.innerHTML = `
            <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10z"></path></svg>
            ${t('duas.menu')}`;
        itemDuasEtapas.addEventListener('click', (e) => {
            e.preventDefault();
            abrirModalDuasEtapas();
        });
        botaoSair.before(itemDuasEtapas);
    }

    const poucosCodigos = sessionStorage.getItem('avisoCodigosRecuperacao');
    if (poucosCodigos !== null) {
        sessionStorage.removeItem('avisoCodigosRecuperacao');
        mostrarAviso(t('duas.poucos_codigos', { n: poucosCodigos }), 'erro');
    }

    const usuarioLogado = JSON.parse(localStorage.getItem('usuario'));

    if (usuarioLogado && usuarioLogado.nome) {
        const spanNome = document.querySelector('.user-name');
        const spanInicial = document.querySelector('.user-initials');

        if (spanNome) {
            spanNome.textContent = usuarioLogado.nome;
        }

        if (spanInicial) {
            const inicial = usuarioLogado.nome.charAt(0).toUpperCase();
            spanInicial.textContent = inicial;
        }
    }
});

function abrirModalSenha() {
    let modal = document.getElementById('modal-senha');
    if (!modal) {
        modal = document.createElement('div');
        modal.id = 'modal-senha';
        modal.className = 'modal-senha-overlay';
        modal.innerHTML = `
            <div class="modal-senha" role="dialog" aria-modal="true" aria-labelledby="modal-senha-titulo">
                <h2 id="modal-senha-titulo">${t('senha.titulo')}</h2>
                <p class="modal-senha-subtitulo">${t('senha.subtitulo')}</p>
                <form id="form-senha">
                    <label for="senha-atual">${t('senha.atual')}</label>
                    <input type="password" id="senha-atual" autocomplete="current-password" required>
                    <label for="senha-nova">${t('senha.nova_minimo')}</label>
                    <input type="password" id="senha-nova" autocomplete="new-password" minlength="10" maxlength="72" required>
                    <label for="senha-confirmar">${t('senha.repetir')}</label>
                    <input type="password" id="senha-confirmar" autocomplete="new-password" minlength="10" maxlength="72" required>
                    <p class="modal-senha-erro" id="senha-erro" hidden></p>
                    <div class="modal-senha-acoes">
                        <button type="button" class="btn-mini btn-mini-secundario" id="senha-cancelar">${t('comum.cancelar')}</button>
                        <button type="submit" class="btn-mini">${t('senha.salvar')}</button>
                    </div>
                </form>
            </div>`;
        document.body.appendChild(modal);

        const fechar = () => { modal.hidden = true; };
        modal.querySelector('#senha-cancelar').addEventListener('click', fechar);
        modal.addEventListener('click', (e) => { if (e.target === modal) fechar(); });
        document.addEventListener('keydown', (e) => { if (e.key === 'Escape') fechar(); });

        modal.querySelector('#form-senha').addEventListener('submit', async (e) => {
            e.preventDefault();
            const erro = modal.querySelector('#senha-erro');
            const novaSenha = modal.querySelector('#senha-nova').value;
            if (novaSenha !== modal.querySelector('#senha-confirmar').value) {
                erro.textContent = t('senha.diferentes');
                erro.hidden = false;
                return;
            }

            await comBotaoOcupado(e.submitter || modal.querySelector('button[type="submit"]'), async () => {
                const response = await apiFetch('/api/usuarios/me/senha', {
                    method: 'PUT',
                    headers: { 'Content-Type': 'application/json' },
                    body: JSON.stringify({ senhaAtual: modal.querySelector('#senha-atual').value, novaSenha })
                });
                if (!response.ok) {
                    erro.textContent = await response.text();
                    erro.hidden = false;
                    return;
                }
                fechar();
                mostrarAviso((await response.json()).mensagem, 'sucesso');
            });
        });
    }

    modal.querySelector('#form-senha').reset();
    modal.querySelector('#senha-erro').hidden = true;
    modal.hidden = false;
    modal.querySelector('#senha-atual').focus();
}

async function abrirModalDuasEtapas() {
    let modal = document.getElementById('modal-duas-etapas');
    if (!modal) {
        modal = document.createElement('div');
        modal.id = 'modal-duas-etapas';
        modal.className = 'modal-senha-overlay';
        modal.innerHTML = '<div class="modal-senha modal-duas-etapas" role="dialog" aria-modal="true" aria-labelledby="duas-titulo"></div>';
        document.body.appendChild(modal);
        modal.addEventListener('click', (e) => { if (e.target === modal) modal.hidden = true; });
        document.addEventListener('keydown', (e) => { if (e.key === 'Escape') modal.hidden = true; });
    }
    const caixa = modal.querySelector('.modal-duas-etapas');
    const fechar = () => { modal.hidden = true; };

    function tela(subtitulo, corpoHtml) {
        caixa.innerHTML = `
            <h2 id="duas-titulo">${t('duas.menu')}</h2>
            <p class="modal-senha-subtitulo">${subtitulo}</p>
            ${corpoHtml}
            <p class="modal-senha-erro" id="duas-erro" hidden></p>`;
    }

    function mostrarErro(texto) {
        const erro = caixa.querySelector('#duas-erro');
        erro.textContent = texto;
        erro.hidden = false;
    }

    async function enviar(caminho, dados) {
        return apiFetch(`/api/usuarios/me/duas-etapas${caminho}`, {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify(dados)
        });
    }

    function formulario(campos, textoBotao, aoEnviar) {
        const html = campos.map(c => `
            <label for="duas-${c}">${t(c === 'senha' ? 'duas.senha' : 'duas.codigo')}</label>
            ${c === 'senha'
                ? '<input type="password" id="duas-senha" autocomplete="current-password" required>'
                : '<input type="text" id="duas-codigo" inputmode="numeric" autocomplete="one-time-code" maxlength="11" required>'}`).join('');
        caixa.insertAdjacentHTML('beforeend', `
            <form class="form-modal" id="duas-form">${html}
                <div class="modal-senha-acoes">
                    <button type="button" class="btn-mini btn-mini-secundario" id="duas-cancelar">${t('comum.cancelar')}</button>
                    <button type="submit" class="btn-mini">${textoBotao}</button>
                </div>
            </form>`);
        caixa.appendChild(caixa.querySelector('#duas-erro'));
        caixa.querySelector('#duas-cancelar').addEventListener('click', fechar);
        caixa.querySelector('#duas-form').addEventListener('submit', async (e) => {
            e.preventDefault();
            const valores = Object.fromEntries(campos.map(c => [c, caixa.querySelector(`#duas-${c}`).value]));
            await comBotaoOcupado(e.submitter, () => aoEnviar(valores));
        });
        caixa.querySelector('input').focus();
    }

    function mostrarCodigos(codigos) {
        tela(t('duas.codigos_texto'), `
            <ul class="codigos-recuperacao">${codigos.map(c => `<li>${escaparHtml(c)}</li>`).join('')}</ul>
            <div class="modal-senha-acoes">
                <button type="button" class="btn-mini btn-mini-secundario" id="duas-copiar">${t('duas.copiar')}</button>
                <button type="button" class="btn-mini btn-mini-secundario" id="duas-baixar">${t('duas.baixar')}</button>
                <button type="button" class="btn-mini" id="duas-guardei">${t('duas.guardei')}</button>
            </div>`);
        const texto = `${t('duas.arquivo_cabecalho')}\n\n${codigos.join('\n')}\n`;
        caixa.querySelector('#duas-copiar').addEventListener('click', async () => {
            try {
                await navigator.clipboard.writeText(texto);
                mostrarAviso(t('duas.copiado'), 'sucesso');
            } catch (e) {
                mostrarErro(t('duas.copiar_falhou'));
            }
        });
        caixa.querySelector('#duas-baixar').addEventListener('click', () => {
            const link = document.createElement('a');
            link.href = URL.createObjectURL(new Blob([texto], { type: 'text/plain' }));
            link.download = 'organizador-codigos-de-recuperacao.txt';
            link.click();
            setTimeout(() => URL.revokeObjectURL(link.href), 1000);
        });
        caixa.querySelector('#duas-guardei').addEventListener('click', fechar);
    }

    function telaDesligada() {
        tela(t('duas.desligada_texto'), '');
        formulario(['senha'], t('duas.comecar'), async ({ senha }) => {
            const response = await enviar('/iniciar', { senha });
            if (!response.ok) return mostrarErro(await response.text());
            telaQrCode(await response.json());
        });
    }

    function telaQrCode({ segredo, qrCode }) {
        const qrSeguro = String(qrCode).startsWith('data:image/svg+xml;base64,') ? qrCode : '';
        const chaveLegivel = String(segredo).replace(/(.{4})/g, '$1 ').trim();
        tela(t('duas.qr_texto'), `
            <img class="qr-duas-etapas" src="${escaparHtml(qrSeguro)}" alt="QR code">
            <p class="chave-manual">${t('duas.chave_manual')}<br><code>${escaparHtml(chaveLegivel)}</code></p>`);
        formulario(['codigo'], t('duas.ativar'), async ({ codigo }) => {
            const response = await enviar('/confirmar', { codigo });
            if (!response.ok) return mostrarErro(await response.text());
            const dados = await response.json();
            mostrarAviso(dados.mensagem, 'sucesso');
            mostrarCodigos(dados.codigosRecuperacao);
        });
    }

    function telaLigada(restantes) {
        tela(`${t('duas.ligada_texto')} ${t('duas.restantes', { n: restantes })}`, `
            <div class="modal-senha-acoes">
                <button type="button" class="btn-mini btn-mini-secundario" id="duas-novos">${t('duas.novos_codigos')}</button>
                <button type="button" class="btn-mini btn-perigo" id="duas-desligar">${t('duas.desligar')}</button>
            </div>`);
        caixa.querySelector('#duas-novos').addEventListener('click', () => {
            tela(t('duas.novos_codigos_texto'), '');
            formulario(['codigo'], t('duas.gerar'), async ({ codigo }) => {
                const response = await enviar('/codigos', { codigo });
                if (!response.ok) return mostrarErro(await response.text());
                mostrarCodigos((await response.json()).codigosRecuperacao);
            });
        });
        caixa.querySelector('#duas-desligar').addEventListener('click', () => {
            tela(t('duas.desligar_texto'), '');
            formulario(['senha', 'codigo'], t('duas.desligar'), async (dados) => {
                const response = await enviar('/desativar', dados);
                if (!response.ok) return mostrarErro(await response.text());
                mostrarAviso((await response.json()).mensagem, 'sucesso');
                fechar();
            });
        });
    }

    tela('…', '');
    modal.hidden = false;
    try {
        const response = await apiFetch('/api/usuarios/me/duas-etapas');
        if (!response.ok) throw new Error();
        const estado = await response.json();
        if (estado.ativo) telaLigada(estado.codigosRestantes);
        else if (!estado.disponivel) tela(t('duas.indisponivel'), '');
        else telaDesligada();
    } catch (e) {
        tela(t('comum.sem_conexao'), '');
    }
}

console.log('%c!%c Organizador · codec 140.85 · Felipe de Souza Casale',
    'color:#ef4444;font:900 28px sans-serif', 'color:#10b981;font:600 13px monospace');

(() => {
    const SEQUENCIA = ['ArrowUp', 'ArrowUp', 'ArrowDown', 'ArrowDown', 'ArrowLeft', 'ArrowRight', 'ArrowLeft', 'ArrowRight', 'b', 'a'];
    let posicao = 0;
    let toques = [];

    function alerta() {
        const sinal = document.createElement('div');
        sinal.textContent = '!';
        sinal.setAttribute('aria-hidden', 'true');
        sinal.style.cssText = 'position:fixed;inset:0;display:flex;align-items:center;justify-content:center;'
            + 'font:900 40vmin sans-serif;color:#ef4444;text-shadow:0 0 24px #000;pointer-events:none;z-index:99999;'
            + 'transition:opacity .6s';
        document.body.appendChild(sinal);
        setTimeout(() => { sinal.style.opacity = '0'; }, 700);
        setTimeout(() => sinal.remove(), 1400);
        mostrarAviso('Kept you waiting, huh? · codec 140.85', 'info');
    }

    document.addEventListener('keydown', (evento) => {
        posicao = evento.key === SEQUENCIA[posicao] ? posicao + 1 : (evento.key === SEQUENCIA[0] ? 1 : 0);
        if (posicao === SEQUENCIA.length) { posicao = 0; alerta(); }
    });
    document.addEventListener('click', (evento) => {
        if (!evento.target.closest?.('.logo .icon')) return;
        const agora = Date.now();
        toques = [...toques.filter(t => agora - t < 2000), agora];
        if (toques.length >= 7) { toques = []; alerta(); }
    });
})();
