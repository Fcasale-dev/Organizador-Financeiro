document.addEventListener('DOMContentLoaded', () => {
    const fileInput = document.getElementById('image-file-input');
    const dropZone = document.querySelector('.drop-zone');
    const statusText = document.querySelector('.drop-zone-text');
    const sourceItems = document.querySelectorAll('.source-option-item');

    let tipoSelecionado = 'nota';

    sourceItems.forEach(item => {
        item.addEventListener('click', () => {
            sourceItems.forEach(i => i.classList.remove('active'));
            item.classList.add('active');
            tipoSelecionado = item.dataset.type;
            ajustarFormatos();
            tipoDoHistorico = tipoSelecionado;
            carregarHistorico();

            document.querySelectorAll('.dicas-bloco').forEach(bloco => {
                bloco.hidden = bloco.dataset.dicas !== tipoSelecionado;
            });
        });
    });

    let processando = false;

    dropZone.addEventListener('click', () => { if (!processando) fileInput.click(); });

    ['dragover', 'dragleave', 'drop'].forEach(evento => {
        dropZone.addEventListener(evento, (e) => e.preventDefault());
    });
    dropZone.addEventListener('dragover', () => dropZone.classList.add('drag-over'));
    dropZone.addEventListener('dragleave', () => dropZone.classList.remove('drag-over'));
    dropZone.addEventListener('drop', (e) => {
        dropZone.classList.remove('drag-over');
        const arquivo = e.dataTransfer.files[0];
        if (arquivo) processarArquivo(arquivo);
    });

    fileInput.addEventListener('change', (e) => {
        const arquivo = e.target.files[0];
        if (arquivo) processarArquivo(arquivo);
    });

    const FOTOS = ['image/png', 'image/jpeg', 'image/jpg', 'image/webp'];
    const subtexto = document.querySelector('.drop-zone-subtext');
    const envioSub = document.querySelector('[data-i18n="nota.envio_sub"], [data-i18n="nota.envio_sub_pdf"]');
    function ajustarFormatos() {
        const nota = tipoSelecionado === 'nota';
        fileInput.accept = nota ? 'image/*' : 'application/pdf';
        subtexto.dataset.i18n = nota ? 'nota.formatos_foto' : 'nota.formatos_pdf';
        subtexto.textContent = t(subtexto.dataset.i18n);
        if (envioSub) {
            envioSub.dataset.i18n = nota ? 'nota.envio_sub' : 'nota.envio_sub_pdf';
            envioSub.textContent = t(envioSub.dataset.i18n);
        }
    }
    ajustarFormatos();

    async function processarArquivo(arquivo) {
        if (processando) return;
        const nota = tipoSelecionado === 'nota';
        const ehPdf = arquivo.type === 'application/pdf' || arquivo.name.toLowerCase().endsWith('.pdf');
        if (nota && !FOTOS.includes(arquivo.type)) {
            mostrarErro(t('nota.so_foto'));
            return;
        }
        if (!nota && !ehPdf) {
            mostrarErro(t('nota.so_pdf'));
            return;
        }

        processando = true;
        dropZone.classList.add('ocupada');
        statusText.textContent = t('nota.processando');

        const formData = new FormData();

        formData.append('file', await reduzirFoto(arquivo));

        const endpoint = tipoSelecionado === 'nota'
            ? '/api/transacoes/upload/nota-fiscal'
            : '/api/transacoes/upload';

        try {
            // A API desiste da IA em 30 s; os 90 s daqui cobrem a própria conexão travar.
            const response = await apiFetch(endpoint, {
                method: 'POST',
                body: formData,
                signal: AbortSignal.timeout(90000)
            });

            if (response.ok) {
                const resultado = await response.json();
                const valor = new Intl.NumberFormat(LOCALE_FORMATO, { style: 'currency', currency: 'BRL' }).format(resultado.amount);

                const dadosAviso = { descricao: resultado.descricao, valor };
                if (resultado.pagamentoId != null) {
                    mostrarAviso(t('nota.ligada_ao_pagamento', dadosAviso), 'sucesso');
                } else if (resultado.possivelDuplicada) {
                    mostrarAviso(t('nota.possivel_duplicada', dadosAviso), 'alerta');
                } else if (resultado.status === 'CONFIRMADA') {
                    mostrarAviso(t(resultado.tipoTransacao === 'ENTRADA' ? 'nota.importado_entrada' : 'nota.importado', dadosAviso), 'sucesso');
                } else {
                    mostrarAviso(t('nota.lido', dadosAviso), 'sucesso');
                }
                carregarHistorico();
            } else if (response.status === 409) {
                mostrarAviso(await response.text());
            } else {
                const erro = await response.text();

                console.error(`Erro ${response.status} em ${endpoint}:`, erro);
                mostrarErro(erro, t('nota.erro_ler'));
            }
        } catch (error) {
            console.error('Erro:', error);
            mostrarErro(t(error.name === 'TimeoutError' ? 'nota.demorou' : 'comum.sem_conexao'));
        } finally {
            statusText.textContent = t('comum.clique_ou_arraste');
            fileInput.value = '';
            dropZone.classList.remove('ocupada');
            processando = false;
        }
    }

    carregarHistorico();
});

async function reduzirFoto(arquivo) {
    const LADO_MAXIMO = 2000;
    if (!arquivo.type.startsWith('image/')) return arquivo;
    try {
        const imagem = await createImageBitmap(arquivo, { imageOrientation: 'from-image' });
        const escala = Math.min(1, LADO_MAXIMO / Math.max(imagem.width, imagem.height));
        if (escala === 1 && arquivo.size <= 1024 * 1024) {
            imagem.close();
            return arquivo;
        }
        const canvas = document.createElement('canvas');
        canvas.width = Math.round(imagem.width * escala);
        canvas.height = Math.round(imagem.height * escala);
        canvas.getContext('2d').drawImage(imagem, 0, 0, canvas.width, canvas.height);
        imagem.close();
        const blob = await new Promise(resolve => canvas.toBlob(resolve, 'image/jpeg', 0.85));
        if (!blob || blob.size >= arquivo.size) return arquivo;
        const nome = arquivo.name.replace(/\.[^.]+$/, '') + '.jpg';
        return new File([blob], nome, { type: 'image/jpeg' });
    } catch (erro) {
        console.warn('Não foi possível reduzir a foto; enviando a original.', erro);
        return arquivo;
    }
}

let uploadsDoHistorico = [];
let tipoDoHistorico = 'nota';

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
        const eNotas = tipoDoHistorico === 'nota';
        document.querySelector('.recent-uploads-card .subtitle').textContent = t(eNotas ? 'nota.recentes_sub_notas' : 'nota.recentes_sub_comprovantes');
        const response = await apiFetch(`/api/transacoes/importacoes?tipos=${eNotas ? 'NOTA_FISCAL' : 'COMPROVANTE'}&limite=50`);
        if (!response.ok) throw new Error(`Status ${response.status}`);
        const uploads = await response.json();
        if (eNotas !== (tipoDoHistorico === 'nota')) return;

        if (uploads.length === 0) {
            lista.innerHTML = `<p class="estado-vazio">${t(eNotas ? 'nota.nenhum_nota' : 'nota.nenhum_comprovante')}</p>`;
            return;
        }

        uploadsDoHistorico = uploads;
        mostrarComVerMais(lista, uploads.map(u => {
            const data = new Date(u.criadaEm).toLocaleString(LOCALE_TEXTO, {
                day: '2-digit', month: 'short', year: 'numeric', hour: '2-digit', minute: '2-digit'
            });
            const eNota = u.tipo === 'NOTA_FISCAL';
            const periodo = textoPeriodo(u.inicio, u.fim);

            const badge = `<span class="transactions-badge">${t(eNota ? 'nota.badge_nota' : 'nota.badge_comprovante')}</span>`;
            return `
                <div class="upload-history-item">
                    <div class="file-icon-wrapper">${eNota ? '🧾' : '📄'}</div>
                    <div class="file-info">
                        <h3 title="${escaparHtml(u.nomeArquivo)}">${escaparHtml(u.nomeArquivo)}</h3>
                        <p>${escaparHtml(data)}${periodo ? ` · ${escaparHtml(periodo)}` : ''}</p>
                    </div>
                    <div class="file-meta">${badge}${botaoApagarUpload(u)}</div>
                </div>
            `;
        }));
    } catch (erro) {
        console.error('Erro ao carregar histórico de uploads:', erro);
        lista.innerHTML = `<p class="estado-vazio">${t('comum.erro_historico')}</p>`;
    }
}
