const ICONE_ARQUIVO = `
    <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
        <path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z"></path>
        <polyline points="14 2 14 8 20 8"></polyline>
        <line x1="16" y1="13" x2="8" y2="13"></line>
        <line x1="16" y1="17" x2="8" y2="17"></line>
    </svg>`;

document.addEventListener('DOMContentLoaded', () => {
    const sourceOptions = document.querySelectorAll('.source-option-item');
    const fileInput = document.getElementById('extrato-file-input');
    const dropZone = document.querySelector('.drop-zone');
    const conteudoOriginalDropZone = dropZone.innerHTML;

    let selectedSource = document.querySelector('.source-option-item.active').dataset.origem;
    origemDoHistorico = selectedSource;

    carregarHistorico();

    sourceOptions.forEach(option => {
        option.addEventListener('click', () => {
            sourceOptions.forEach(opt => opt.classList.remove('active'));
            option.classList.add('active');

            selectedSource = option.dataset.origem;
            origemDoHistorico = selectedSource;
            mostrarHistorico();
            document.querySelectorAll('.dicas-bloco').forEach(bloco => {
                bloco.hidden = bloco.dataset.dicas !== selectedSource;
            });
        });
    });

    let enviando = false;

    dropZone.addEventListener('click', () => { if (!enviando) fileInput.click(); });

    // Sem isso o navegador abre o PDF solto na aba.
    ['dragover', 'dragleave', 'drop'].forEach(evento => {
        dropZone.addEventListener(evento, (e) => e.preventDefault());
    });
    dropZone.addEventListener('dragover', () => dropZone.classList.add('drag-over'));
    dropZone.addEventListener('dragleave', () => dropZone.classList.remove('drag-over'));
    dropZone.addEventListener('drop', (e) => {
        dropZone.classList.remove('drag-over');
        const arquivo = e.dataTransfer.files[0];
        if (arquivo) enviarArquivo(arquivo);
    });

    fileInput.addEventListener('change', (e) => {
        const file = e.target.files[0];
        if (file) enviarArquivo(file);
    });

    async function enviarArquivo(file) {
        if (enviando) return;
        if (!file.name.toLowerCase().endsWith('.pdf')) {
            mostrarErro(t('up.formato_invalido'));
            return;
        }
        enviando = true;
        dropZone.classList.add('ocupada');

        dropZone.innerHTML = `<p>${escaparHtml(t('up.enviando', { arquivo: file.name }))}</p>`;

        const formData = new FormData();
        formData.append("file", file);
        formData.append("origem", selectedSource);

        try {
            const response = await apiFetch('/api/transacoes/upload/pdf', {
                method: 'POST',
                body: formData
            });

            if (response.ok) {
                const salvas = await response.json();
                if (salvas.length === 0) {
                    mostrarAviso(t('up.nada_novo'));
                } else {
                    mostrarAviso(tQuantidade(salvas.length, 'up.importado_um', 'up.importado_varios'), 'sucesso');
                }
                carregarHistorico();
            } else {
                const erro = await response.text();
                mostrarErro(erro, t('up.erro'));
            }
        } catch (error) {
            console.error('Erro:', error);
            mostrarErro(t('comum.sem_conexao'));
        } finally {
            dropZone.innerHTML = conteudoOriginalDropZone;
            fileInput.value = '';
            dropZone.classList.remove('ocupada');
            enviando = false;
        }
    }
});

let uploadsDoHistorico = [];
let origemDoHistorico = null;

function origemDoUpload(upload) {
    return upload.linhasDeCartao * 2 > upload.quantidadeTransacoes ? 'CARTAO_CREDITO' : 'CONTA_BANCARIA';
}

document.addEventListener('click', evento => {
    const botao = evento.target.closest('#historico-uploads [data-apagar-upload]');
    if (!botao) return;
    const upload = uploadsDoHistorico.find(u => String(u.id) === botao.dataset.apagarUpload);
    if (!upload) return;
    comBotaoOcupado(botao, async () => {
        if (await apagarUpload(upload)) await carregarHistorico();
    });
});

async function carregarHistorico() {
    const lista = document.getElementById('historico-uploads');
    try {
        const response = await apiFetch('/api/transacoes/importacoes?tipos=EXTRATO_PDF&limite=100');
        if (!response.ok) throw new Error(`Status ${response.status}`);
        uploadsDoHistorico = await response.json();
        mostrarHistorico();
    } catch (erro) {
        console.error('Erro ao carregar histórico de uploads:', erro);
        lista.innerHTML = `<p class="estado-vazio">${t('comum.erro_historico')}</p>`;
    }
}

function mostrarHistorico() {
    const lista = document.getElementById('historico-uploads');
    const cartao = origemDoHistorico === 'CARTAO_CREDITO';
    document.querySelector('.recent-uploads-card .subtitle').textContent = t(cartao ? 'up.recentes_sub_cartao' : 'up.recentes_sub_conta');
    const uploads = uploadsDoHistorico.filter(u => origemDoUpload(u) === origemDoHistorico);

    if (uploads.length === 0) {
        lista.innerHTML = `<p class="estado-vazio">${t(cartao ? 'up.nenhum_cartao' : 'up.nenhum_conta')}</p>`;
        return;
    }
    mostrarComVerMais(lista, uploads.map(u => {
        const data = new Date(u.criadaEm).toLocaleString(LOCALE_TEXTO, {
            day: '2-digit', month: 'short', year: 'numeric', hour: '2-digit', minute: '2-digit'
        });
        const qtd = u.quantidadeTransacoes;
        const periodo = textoPeriodo(u.inicio, u.fim);
        return `
            <div class="upload-history-item">
                <div class="file-icon-wrapper">${ICONE_ARQUIVO}</div>
                <div class="file-info">
                    <h3 title="${escaparHtml(u.nomeArquivo)}">${escaparHtml(u.nomeArquivo)}</h3>
                    <p>${escaparHtml(data)}${periodo ? ` · ${escaparHtml(periodo)}` : ''}</p>
                </div>
                <div class="file-meta">
                    <span class="transactions-badge" title="${t('up.badge_titulo')}">${tQuantidade(qtd, 'comum.transacao', 'comum.transacoes')}</span>
                    ${botaoApagarUpload(u)}
                </div>
            </div>
        `;
    }));
}
