const API_URL = '/api/transacoes';
const API_CAT_URL = '/api/categorias';

const tbody = document.querySelector('.main-transactions-table tbody');
const searchInput = document.getElementById('search-input');
const sourceFilter = document.getElementById('source-filter');
const categoryFilter = document.getElementById('category-filter');

const calendarioFiltro = criarCalendario(document.getElementById('month-filter'), () => aoMudarFiltro(), {
    anosComDados: () => new Set(transacoesGlobais.map(t => t.dataGasto.slice(0, 4))),
});
const statusFilter = document.getElementById('status-filter');

if (new URLSearchParams(window.location.search).get('status') === 'pendente') {
    statusFilter.value = 'pendente';
}

const menuOrigem = criarMenuSelect(sourceFilter, { seta: true });
const menuCategoria = criarMenuSelect(categoryFilter, { seta: true, busca: true });
const menuStatus = criarMenuSelect(statusFilter, { seta: true });

let transacoesGlobais = [];
let categoriasGlobais = [];

let ultimoUpload = null;

const POR_PAGINA = 200;
let limiteVisivel = POR_PAGINA;

function aoMudarFiltro() {
    limiteVisivel = POR_PAGINA;
    aplicarFiltros();
}

function escolherMesInicial(parametros) {
    if (parametros.get('mes') || parametros.get('status') === 'pendente' || parametros.get('upload') === 'ultimo') return;
    if (transacoesGlobais.length === 0) return;
    const hoje = new Date();
    const mesAtual = `${hoje.getFullYear()}-${String(hoje.getMonth() + 1).padStart(2, '0')}`;
    if (transacoesGlobais.some(t => t.dataGasto.startsWith(mesAtual))) {
        calendarioFiltro.definir(mesAtual);
        return;
    }
    const ultimoMes = transacoesGlobais[0].dataGasto.slice(0, 7);
    calendarioFiltro.definir(ultimoMes);
    const [ano, mes] = ultimoMes.split('-').map(Number);
    mostrarAviso(t('tr.mes_sem_transacoes', {
        atual: nomeMesIdioma(hoje.getMonth()),
        mostrando: `${nomeMesIdioma(mes - 1)} ${ano}`
    }));
}

const usuarioLogado = JSON.parse(localStorage.getItem('usuario'));

if (!usuarioLogado) {
    window.location.href = 'login.html';
}

document.addEventListener('DOMContentLoaded', async () => {
    [menuOrigem, menuCategoria, menuStatus].forEach(menu => menu.atualizar());

    const parametros = new URLSearchParams(window.location.search);

    const mes = parametros.get('mes');
    if (mes && /^\d{4}-\d{2}$/.test(mes)) calendarioFiltro.definir(mes);

    await carregarCategoriasDoBanco();
    const carga = carregarTransacoesDoBanco();
    configurarEventosDeFiltro();

    await carga;
    if (parametros.get('upload') === 'ultimo') comBotaoOcupado(null, mostrarUltimoUpload);
});

async function carregarCategoriasDoBanco() {
    try {
        const response = await apiFetch(API_CAT_URL);
        if (response.ok) {
            categoriasGlobais = await response.json();

            atualizarDropdownFiltro();
        }
    } catch (error) {
        console.error('Erro ao carregar categorias:', error);
    }
}

function atualizarDropdownFiltro() {
    if (categoryFilter) {
        categoryFilter.innerHTML = `<option value="">${t('tr.todas_categorias')}</option>`;
        categoriasGlobais.forEach(cat => {
            categoryFilter.innerHTML += `<option value="${escaparHtml(cat.id)}" data-cor="${corSegura(cat.corHex)}">${escaparHtml(cat.nomeCategoria)}</option>`;
        });
        menuCategoria.atualizar();
    }
}

function ordenarPorDataDesc(lista) {
    return [...lista].sort((a, b) => {
        if (a.dataGasto === b.dataGasto) {
            return (b.id || 0) - (a.id || 0);
        }
        return a.dataGasto < b.dataGasto ? 1 : -1;
    });
}

async function carregarTransacoesDoBanco() {
    try {
        tbody.innerHTML = `<tr><td colspan="5" style="text-align: center; padding: 20px;">${t('tr.carregando')}</td></tr>`;

        const response = await apiFetch(API_URL);

        if (response.ok) {
            const dados = await response.json();
            transacoesGlobais = ordenarPorDataDesc(dados);
            escolherMesInicial(new URLSearchParams(window.location.search));
            aplicarFiltros();
        } else {
            tbody.innerHTML = `<tr><td colspan="5" style="text-align: center; color: red; padding: 20px;">${t('tr.erro_carregar')}</td></tr>`;
        }
    } catch (error) {
        tbody.innerHTML = `<tr><td colspan="5" style="text-align: center; color: red; padding: 20px;">${t('tr.erro_rede')}</td></tr>`;
    }
}

function renderizarTabela(listaDeTransacoes, buscaEmTodos = null) {
    tbody.innerHTML = '';

    if (buscaEmTodos) {
        const aviso = document.createElement('tr');
        aviso.className = 'linha-aviso-tabela';
        aviso.innerHTML = `<td colspan="5"></td>`;
        aviso.firstElementChild.textContent = t('tr.busca_todos_meses', { termo: buscaEmTodos });
        tbody.appendChild(aviso);
    }

    if (listaDeTransacoes.length === 0) {
        tbody.insertAdjacentHTML('beforeend', `<tr><td colspan="5" style="text-align: center; padding: 20px; color: #888;">${t('tr.nenhuma')}</td></tr>`);
        return;
    }

    if (ultimoUpload) {
        let ultimaDoUpload = -1;
        listaDeTransacoes.forEach((tr, i) => { if (ultimoUpload.ids.has(tr.id)) ultimaDoUpload = i; });
        limiteVisivel = Math.max(limiteVisivel, ultimaDoUpload + 1);
    }
    const listaCompleta = listaDeTransacoes;
    const faltam = listaCompleta.length - limiteVisivel;
    listaDeTransacoes = listaCompleta.slice(0, limiteVisivel);

    const mesesComFatura = mesesComFaturaImportada(transacoesGlobais);
    const notasPorPagamento = new Map();
    transacoesGlobais.filter(ehNotaJaPaga).forEach(detalhe => {
        if (!notasPorPagamento.has(detalhe.pagamentoId)) notasPorPagamento.set(detalhe.pagamentoId, []);
        notasPorPagamento.get(detalhe.pagamentoId).push(detalhe);
    });
    const reembolsoPorCompra = new Map(transacoesGlobais.filter(ehReembolsoLigado).map(r => [r.estornoDe, r]));

    let mesAnterior = null;
    listaDeTransacoes.forEach(transacao => {
        const mes = transacao.dataGasto.slice(0, 7);
        if (mes !== mesAnterior) {
            tbody.appendChild(criarCabecalhoMes(mes, listaCompleta, mesesComFatura, reembolsoPorCompra));
            mesAnterior = mes;
        }

        const tr = document.createElement('tr');

        const dataFormatada = formatarData(transacao.dataGasto);
        const eSaida = transacao.tipoTransacao === 'SAIDA';
        const valorFormatado = (eSaida ? '-' : '') + formatarMoeda(transacao.amount);
        const classeValor = eSaida ? 'amount-negative' : 'amount-positive';
        const tagOrigemHtml = obterTagOrigem(transacao.tipoOrigem);

        const categoriaId = transacao.categoria ? transacao.categoria.id : '';
        const opcaoSemCategoria = `<option value="" ${categoriaId ? '' : 'selected'}>${t('comum.sem_categoria')}</option>`;

        const optionsHtml = categoriasGlobais.map(cat => `
            <option value="${escaparHtml(cat.id)}" data-cor="${corSegura(cat.corHex)}" ${categoriaId == cat.id ? 'selected' : ''}>
                ${escaparHtml(cat.nomeCategoria)}
            </option>
        `).join('');

        const doUltimoUpload = ultimoUpload !== null && ultimoUpload.ids.has(transacao.id);
        if (doUltimoUpload) tr.classList.add('linha-ultimo-upload');

        tr.innerHTML = `
            <td class="col-date">${dataFormatada}</td>
            <td class="col-desc">
                <span class="desc-linha"><span class="desc-texto${transacao.manual ? ' desc-manual' : ''}">${escaparHtml(transacao.descricao)}</span>${transacao.manual
                    ? `<span class="acoes-manual"><button type="button" class="btn-icone btn-icone-editar btn-editar-manual" title="${escaparHtml(t('tr.editar_manual'))}" aria-label="${escaparHtml(t('tr.editar_manual'))}">${ICONE_LAPIS}</button><button type="button" class="btn-icone btn-icone-apagar btn-apagar-manual" title="${escaparHtml(t('tr.apagar_manual'))}" aria-label="${escaparHtml(t('tr.apagar_manual'))}">${ICONE_LIXEIRA}</button></span>`
                    : ''}</span>
                <span class="desc-etiquetas">${doUltimoUpload ? `<span class="badge-ultimo-upload">${t('tr.badge_ultimo_upload')}</span>` : ''}${ehFaturaDuplicada(transacao, mesesComFatura)
                    ? `<span class="badge-fatura-detalhada" title="${t('tr.fatura_detalhada_dica')}">${t('tr.fatura_detalhada')}</span>`
                    : ''}${transacao.pendenteEnvio
                    ? `<span class="badge-fila${transacao.erroEnvio ? ' badge-fila-erro' : ''}" title="${escaparHtml(transacao.erroEnvio || t('offline.badge_dica'))}">${t(transacao.erroEnvio ? 'offline.badge_erro' : 'offline.badge')}</span> <button type="button" class="btn-descartar-fila">${t('offline.descartar')}</button>`
                    : ''}${etiquetaDaNota(transacao, notasPorPagamento)}${etiquetaDoReembolso(transacao, reembolsoPorCompra)}${transacao.status === 'PENDENTE'
                    ? `<span class="badge-pendente">${t('tr.badge_pendente')}</span> <button type="button" class="btn-revisar">${t('tr.revisar')}</button>`
                    : ''}</span>
            </td>
            <td class="col-category">
                <div class="select-custom-wrapper">
                    <select class="table-select-input" data-id="${escaparHtml(transacao.id)}">
                        ${opcaoSemCategoria}
                        ${optionsHtml}
                    </select>
                </div>
            </td>
            <td class="col-source">${tagOrigemHtml}</td>
            <td class="col-amount ${classeValor}" style="text-align: right;">${valorFormatado}</td>
        `;

        const descricaoEl = tr.querySelector('.desc-texto');
        descricaoEl.addEventListener('click', () => {
            if (descricaoEl.classList.contains('desc-cortada')) abrirDetalhe(transacao, tr);
        });
        descricaoEl.addEventListener('keydown', evento => {
            if (!descricaoEl.classList.contains('desc-cortada')) return;
            if (evento.key === 'Enter' || evento.key === ' ') {
                evento.preventDefault();
                abrirDetalhe(transacao, tr);
            }
        });

        const botaoEditar = tr.querySelector('.btn-editar-manual');
        if (botaoEditar) botaoEditar.addEventListener('click', () => abrirNova(transacao));

        const botaoApagar = tr.querySelector('.btn-apagar-manual');
        if (botaoApagar) {
            botaoApagar.addEventListener('click', () => comBotaoOcupado(botaoApagar, () => apagarManual(transacao)));
        }

        const botaoRevisar = tr.querySelector('.btn-revisar');
        if (botaoRevisar) {
            botaoRevisar.addEventListener('click', () => abrirRevisao(transacao));
        }

        const botaoDescartar = tr.querySelector('.btn-descartar-fila');
        if (botaoDescartar) {
            botaoDescartar.addEventListener('click', (e) => {
                e.stopPropagation();
                comBotaoOcupado(botaoDescartar, () => descartarDaFila(transacao));
            });
        }

        const select = tr.querySelector('.table-select-input');

        const { botao: botaoCategoria } = criarMenuSelect(select, { busca: true });
        pintarEtiquetaCategoria(botaoCategoria, categoriaId);
        // Ainda não existe no servidor: a categoria é a escolhida ao lançar.
        if (transacao.pendenteEnvio) botaoCategoria.disabled = true;

        select.addEventListener('change', async (e) => {
            const novoIdCategoria = e.target.value;
            pintarEtiquetaCategoria(botaoCategoria, novoIdCategoria);

            try {
                const response = await apiFetch(`${API_URL}/${transacao.id}/categoria`, {
                    method: 'PATCH',
                    headers: { 'Content-Type': 'application/json' },
                    body: JSON.stringify({
                        categoriaId: novoIdCategoria ? parseInt(novoIdCategoria) : null
                    })
                });

                if (response.ok) {
                    const dadosAtualizados = await response.json();
                    const index = transacoesGlobais.findIndex(t => t.id === transacao.id);
                    if (index !== -1) {
                        transacoesGlobais[index].categoria = dadosAtualizados.categoria;
                    }
                    aplicarFiltros();
                    await oferecerParaParecidas(transacao, dadosAtualizados.categoria);
                } else {
                    const erroMsg = await response.text();
                    mostrarErro(erroMsg, t('tr.erro_salvar'));
                    aplicarFiltros();
                }
            } catch (err) {
                console.error('Erro de rede ao salvar categoria:', err);
                mostrarErro(t('tr.erro_api'));
                aplicarFiltros();
            }
        });

        tbody.appendChild(tr);
    });

    if (faltam > 0) {
        const linha = document.createElement('tr');
        linha.className = 'linha-mostrar-mais';
        linha.innerHTML = `<td colspan="5"><button type="button" class="btn-mostrar-mais">${escaparHtml(
            t('tr.mostrar_mais', { qtd: Math.min(POR_PAGINA, faltam), faltam }))}</button></td>`;
        linha.querySelector('button').addEventListener('click', () => {
            limiteVisivel += POR_PAGINA;
            aplicarFiltros();
        });
        tbody.appendChild(linha);
    }
    encurtarDescricoes();
}

function encurtarDescricoes() {
    tbody.querySelectorAll('.desc-texto').forEach(encurtarDescricao);
}

function encurtarDescricao(el) {
    const completo = el.dataset.completo ?? el.textContent;
    el.dataset.completo = completo;
    el.textContent = completo;
    el.removeAttribute('title');
    marcarCortada(el, false);
    if (cabeNoLimite(el)) return;

    let menor = 0;
    let maior = completo.length;
    while (menor < maior) {
        const meio = Math.ceil((menor + maior) / 2);
        el.textContent = completo.slice(0, meio).trimEnd() + '…';
        if (cabeNoLimite(el)) menor = meio; else maior = meio - 1;
    }
    el.textContent = completo.slice(0, menor).trimEnd() + '…';
    el.title = `${completo}\n${t('tr.detalhe_abrir')}`;
    marcarCortada(el, true);
}

function marcarCortada(el, cortada) {
    el.classList.toggle('desc-cortada', cortada);
    if (cortada) {
        el.setAttribute('role', 'button');
        el.tabIndex = 0;
    } else {
        el.removeAttribute('role');
        el.removeAttribute('tabindex');
    }
}

const detalheModal = document.getElementById('detalheModal');

function abrirDetalhe(transacao, linha) {
    const eSaida = transacao.tipoTransacao === 'SAIDA';
    document.getElementById('detalhe-descricao').textContent = transacao.descricao;

    const valor = document.getElementById('detalhe-valor');
    valor.textContent = (eSaida ? '-' : '') + formatarMoeda(transacao.amount);
    valor.className = `detalhe-valor ${eSaida ? 'amount-negative' : 'amount-positive'}`;

    document.getElementById('detalhe-data').textContent = formatarData(transacao.dataGasto);
    document.getElementById('detalhe-tipo').textContent = t(eSaida ? 'tr.nova_saida' : 'tr.nova_entrada');
    document.getElementById('detalhe-origem').innerHTML = obterTagOrigem(transacao.tipoOrigem);

    const categoria = transacao.categoria
        ? categoriasGlobais.find(cat => String(cat.id) === String(transacao.categoria.id))
        : null;
    const campoCategoria = document.getElementById('detalhe-categoria');
    campoCategoria.innerHTML = categoria
        ? `<span class="detalhe-categoria" style="--cor-categoria: ${corSegura(categoria.corHex)}">${escaparHtml(categoria.nomeCategoria)}</span>`
        : `<span class="detalhe-sem-categoria">${escaparHtml(t('comum.sem_categoria'))}</span>`;

    const etiquetas = document.getElementById('detalhe-etiquetas');
    const daLinha = linha.querySelector('.desc-etiquetas');
    etiquetas.innerHTML = daLinha ? daLinha.innerHTML : '';
    etiquetas.querySelectorAll('button').forEach(botao => botao.remove());
    etiquetas.hidden = etiquetas.textContent.trim() === '';

    detalheModal.style.display = 'flex';
    document.getElementById('detalhe-fechar').focus();
    detalheModal.voltarFoco = linha.querySelector('.desc-texto');
}

function fecharDetalhe() {
    if (detalheModal.style.display === 'none') return;
    detalheModal.style.display = 'none';
    if (detalheModal.voltarFoco) detalheModal.voltarFoco.focus();
}

document.getElementById('detalhe-fechar').addEventListener('click', fecharDetalhe);
detalheModal.addEventListener('click', evento => {
    if (evento.target === detalheModal) fecharDetalhe();
});
document.addEventListener('keydown', evento => {
    if (evento.key === 'Escape') fecharDetalhe();
});

function cabeNoLimite(el) {
    const intervalo = document.createRange();
    intervalo.selectNodeContents(el);
    const linhas = new Map();
    for (const r of intervalo.getClientRects()) {
        if (r.width === 0) continue;
        const topo = Math.round(r.top);
        linhas.set(topo, (linhas.get(topo) || 0) + r.width);
    }
    if (linhas.size <= 1) return true;
    if (linhas.size > 2) return false;
    const ultima = linhas.get(Math.max(...linhas.keys()));
    return ultima <= el.getBoundingClientRect().width / 2;
}

let esperaEncurtar = null;
window.addEventListener('resize', () => {
    clearTimeout(esperaEncurtar);
    esperaEncurtar = setTimeout(encurtarDescricoes, 150);
});

function etiquetaDaNota(transacao, notasPorPagamento) {
    if (ehNotaJaPaga(transacao)) {
        const pagamento = transacoesGlobais.find(outra => outra.id === transacao.pagamentoId);
        const data = pagamento ? formatarData(pagamento.dataGasto) : '?';
        const dica = t(transacao.manual ? 'tr.manual_paga_dica' : 'tr.nota_paga_dica', { data });
        return `<span class="badge-fatura-detalhada" title="${escaparHtml(dica)}">${t('tr.nota_paga')}</span>`;
    }
    const detalhes = notasPorPagamento.get(transacao.id) || [];
    return detalhes.map(detalhe => {
        const chave = detalhe.manual ? 'tr.com_manual' : 'tr.com_nota';
        const dica = detalhe.manual ? t('tr.com_manual_dica', { manual: detalhe.descricao }) : t('tr.com_nota_dica', { nota: detalhe.descricao });
        return `<span class="badge-fatura-detalhada" title="${escaparHtml(dica)}">${t(chave)}</span>`;
    }).join(' ');
}

function etiquetaDoReembolso(transacao, reembolsoPorCompra) {
    if (ehReembolsoLigado(transacao)) {
        const compra = transacoesGlobais.find(outra => outra.id === transacao.estornoDe);
        const dica = t('tr.reembolso_dica', { data: compra ? formatarData(compra.dataGasto) : '?', compra: compra ? compra.descricao : '?' });
        return `<span class="badge-fatura-detalhada" title="${escaparHtml(dica)}">${t('tr.reembolso')}</span>`;
    }
    const reembolso = reembolsoPorCompra.get(transacao.id);
    if (!reembolso) return '';
    const dica = t('tr.devolvida_dica', { data: formatarData(reembolso.dataGasto) });
    return `<span class="badge-fatura-detalhada" title="${escaparHtml(dica)}">${t('tr.devolvida')}</span>`;
}

function criarCabecalhoMes(mes, lista, mesesComFatura, reembolsoPorCompra) {
    const doMes = lista.filter(tr => tr.dataGasto.startsWith(mes));
    const confirmadas = doMes.filter(tr => tr.status !== 'PENDENTE' && !ehFaturaDuplicada(tr, mesesComFatura)
        && !foraDosTotais(tr, reembolsoPorCompra));

    const totalSaidas = confirmadas.filter(tr => tr.tipoTransacao === 'SAIDA' || ehEstornoDeCartao(tr))
        .reduce((total, tr) => total + valorDoGasto(tr), 0);
    const totalEntradas = confirmadas.filter(tr => tr.tipoTransacao === 'ENTRADA' && !ehEstornoDeCartao(tr))
        .reduce((total, tr) => total + Number(tr.amount), 0);
    const [ano, numero] = mes.split('-');

    const tr = document.createElement('tr');
    tr.className = 'linha-mes';
    tr.innerHTML = `
        <td colspan="5">
            <strong>${nomeMesIdioma(Number(numero) - 1)} ${ano}</strong>
            <span class="linha-mes-resumo">${t('tr.mes_resumo', {
                qtd: tQuantidade(doMes.length, 'comum.transacao', 'comum.transacoes'),
                saidas: formatarMoeda(totalSaidas),
                entradas: formatarMoeda(totalEntradas)
            })}</span>
        </td>
    `;
    return tr;
}

function normalizarBusca(texto) {
    return texto.normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase().trim();
}

function lerBuscaDeValor(texto) {
    const partes = texto.trim().match(/^([<>])?\s*(?:R\$)?\s*(\d[\d.,]*)$/i);
    if (!partes) return null;
    const valor = lerValorBR(partes[2]);
    if (isNaN(valor)) return null;
    return { sinal: partes[1] || '=', valor };
}

function bateValor(transacao, busca) {
    const valor = Number(transacao.amount);
    if (busca.sinal === '>') return valor > busca.valor;
    if (busca.sinal === '<') return valor < busca.valor;
    return Math.abs(valor - busca.valor) < 0.005;
}

let ordenarPorValor = false;

function ordenarPeloValorDentroDoMes(lista) {
    return [...lista].sort((a, b) => {
        const mesA = a.dataGasto.slice(0, 7);
        const mesB = b.dataGasto.slice(0, 7);
        if (mesA !== mesB) return mesA < mesB ? 1 : -1;
        const diferenca = Number(b.amount) - Number(a.amount);
        if (diferenca !== 0) return diferenca;
        return a.dataGasto === b.dataGasto ? (b.id || 0) - (a.id || 0) : (a.dataGasto < b.dataGasto ? 1 : -1);
    });
}

function atualizarCabecalhoValor() {
    const botao = document.getElementById('ordenar-valor');
    botao.querySelector('.seta-ordem').textContent = ordenarPorValor ? '↓' : '⇅';
    botao.classList.toggle('ordenando', ordenarPorValor);
    botao.closest('th').setAttribute('aria-sort', ordenarPorValor ? 'descending' : 'none');
}

function aplicarFiltros() {
    const termoBusca = normalizarBusca(searchInput.value);
    const buscaDeValor = lerBuscaDeValor(searchInput.value);
    const origemSelecionada = sourceFilter.value;
    const categoriaSelecionada = categoryFilter.value;
    const dataSelecionada = calendarioFiltro.valor();
    const ignorarMes = Boolean(termoBusca) || ultimoUpload !== null;

    const resultadoFiltrado = transacoesGlobais.filter(t => {
        const bateTexto = normalizarBusca(t.descricao).includes(termoBusca);
        const bateBusca = buscaDeValor
            ? bateValor(t, buscaDeValor) || (buscaDeValor.sinal === '=' && bateTexto)
            : bateTexto;

        let bateOrigem = true;
        if (origemSelecionada === 'credit') bateOrigem = t.tipoOrigem === 'CARTAO_CREDITO';
        if (origemSelecionada === 'bank')   bateOrigem = t.tipoOrigem === 'CONTA_BANCARIA';
        if (origemSelecionada === 'pix')    bateOrigem = t.tipoOrigem === 'PIX';
        if (origemSelecionada === 'boleto') bateOrigem = t.tipoOrigem === 'BOLETO';
        if (origemSelecionada === 'nota_fiscal') bateOrigem = t.tipoOrigem === 'NOTA_FISCAL';
        if (origemSelecionada === 'manual') bateOrigem = Boolean(t.manual);
        if (origemSelecionada === 'dinheiro') bateOrigem = t.tipoOrigem === 'DINHEIRO';

        let bateCategoria = true;
        if (categoriaSelecionada) {
            bateCategoria = t.categoria && String(t.categoria.id) === categoriaSelecionada;
        }

        const bateData = ignorarMes || !dataSelecionada || t.dataGasto.startsWith(dataSelecionada);

        const bateStatus = statusFilter.value !== 'pendente' || t.status === 'PENDENTE';

        return bateBusca && bateOrigem && bateCategoria && bateData && bateStatus;
    });

    const ordenado = ordenarPorValor ? ordenarPeloValorDentroDoMes(resultadoFiltrado) : resultadoFiltrado;
    renderizarTabela(ordenado, termoBusca && dataSelecionada ? searchInput.value.trim() : null);
}

function configurarEventosDeFiltro() {
    if (searchInput) {
        searchInput.addEventListener('input', aoMudarFiltro);
    }

    if (sourceFilter) {
        sourceFilter.addEventListener('change', aoMudarFiltro);
    }

    if (categoryFilter) {
        categoryFilter.addEventListener('change', aoMudarFiltro);
    }

    statusFilter.addEventListener('change', aoMudarFiltro);
    document.getElementById('ordenar-valor').addEventListener('click', () => {
        ordenarPorValor = !ordenarPorValor;
        atualizarCabecalhoValor();
        aoMudarFiltro();
    });
    configurarRevisao();
    configurarNova();
    configurarUltimoUpload();
}

function formatarMoeda(valor) {
    return new Intl.NumberFormat(LOCALE_FORMATO, { style: 'currency', currency: 'BRL' }).format(valor);
}

function formatarData(dataString) {
    if (!dataString) return '';
    const partes = dataString.split('-');
    if (partes.length !== 3) return dataString;
    return `${partes[2]}/${partes[1]}/${partes[0]}`;
}

function obterTagOrigem(tipoOrigem) {
    switch(tipoOrigem) {
        case 'CARTAO_CREDITO': return `<span class="source-tag">${t('tr.origem_cartao')}</span>`;
        case 'CONTA_BANCARIA': return `<span class="source-tag">${t('tr.origem_conta')}</span>`;
        case 'PIX':           return `<span class="source-tag">${t('tr.origem_pix')}</span>`;
        case 'BOLETO':        return `<span class="source-tag">${t('tr.origem_boleto')}</span>`;
        case 'NOTA_FISCAL':   return `<span class="source-tag">${t('tr.origem_nota')}</span>`;
        case 'DINHEIRO':      return `<span class="source-tag">${t('tr.origem_dinheiro')}</span>`;
        default:              return `<span class="source-tag">${t('tr.origem_outros')}</span>`;
    }
}

function pintarEtiquetaCategoria(botao, categoriaId) {
    const categoria = categoriasGlobais.find(cat => String(cat.id) === String(categoriaId));
    botao.classList.toggle('etiqueta-categoria', Boolean(categoria));
    botao.classList.toggle('etiqueta-sem-categoria', !categoria);
    botao.style.setProperty('--cor-categoria', categoria ? corSegura(categoria.corHex) : '');
}

const novaModal = document.getElementById('novaModal');
mascararValorBR(document.getElementById('nova-valor'));
mascararValorBR(document.getElementById('review-valor'));
const novaOrigem = document.getElementById('nova-origem');
const novaCategoria = document.getElementById('nova-categoria');
const menuNovaOrigem = criarMenuSelect(novaOrigem, { seta: true });
const menuNovaCategoria = criarMenuSelect(novaCategoria, { seta: true, busca: true });
const calendarioNova = criarCalendario(document.getElementById('nova-data'), () => {}, { modo: 'dia' });

function pintarCategoriaNova() {
    const opcao = novaCategoria.options[novaCategoria.selectedIndex];
    const cor = opcao && opcao.dataset.cor ? corSegura(opcao.dataset.cor) : '';
    menuNovaCategoria.botao.classList.toggle('com-cor-escolhida', Boolean(cor));
    menuNovaCategoria.botao.style.setProperty('--cor-opcao', cor);
}

function atualizarDicaOrigem() {
    document.getElementById('nova-dica-origem').textContent =
        t(novaOrigem.value === 'DINHEIRO' ? 'tr.nova_dica_dinheiro' : 'tr.nova_dica_extrato');
}

let manualEmEdicao = null;

function abrirNova(transacao = null) {
    manualEmEdicao = transacao;
    const form = document.getElementById('nova-form');
    form.reset();
    document.querySelector('#novaModal h2').textContent = t(transacao ? 'tr.editar_titulo' : 'tr.nova_titulo');
    form.querySelector('button[type="submit"]').textContent = t(transacao ? 'tr.editar_salvar' : 'tr.nova_salvar');
    document.querySelector('#novaModal .modal-subtitulo').hidden = Boolean(transacao);
    novaCategoria.innerHTML = `<option value="">${t('comum.sem_categoria')}</option>`
        + categoriasGlobais.map(cat => `<option value="${escaparHtml(cat.id)}" data-cor="${escaparHtml(cat.corHex || '')}">${escaparHtml(cat.nomeCategoria)}</option>`).join('');
    if (transacao) {
        form.querySelector(`input[name="nova-tipo"][value="${transacao.tipoTransacao}"]`).checked = true;
        document.getElementById('nova-descricao').value = transacao.descricao;
        document.getElementById('nova-valor').value = Number(transacao.amount)
            .toLocaleString('pt-BR', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
        calendarioNova.definir(transacao.dataGasto);
        novaOrigem.value = transacao.tipoOrigem;
        novaCategoria.value = transacao.categoria ? String(transacao.categoria.id) : '';
    } else {
        calendarioNova.definir(dataLocalHoje());
        novaOrigem.value = 'DINHEIRO';
    }
    menuNovaOrigem.atualizar();
    menuNovaCategoria.atualizar();
    pintarCategoriaNova();
    atualizarDicaOrigem();
    novaModal.style.display = 'flex';
    document.getElementById('nova-descricao').focus();
}

function dataLocalHoje() {
    const hoje = new Date();
    return `${hoje.getFullYear()}-${String(hoje.getMonth() + 1).padStart(2, '0')}-${String(hoje.getDate()).padStart(2, '0')}`;
}

function fecharNova() {
    if (menuSelectAberto) menuSelectAberto.fechar();
    novaModal.style.display = 'none';
}

function configurarNova() {
    document.getElementById('btn-nova-transacao').addEventListener('click', () => abrirNova());
    document.getElementById('nova-cancelar').addEventListener('click', fecharNova);
    novaOrigem.addEventListener('change', atualizarDicaOrigem);
    novaCategoria.addEventListener('change', pintarCategoriaNova);

    const form = document.getElementById('nova-form');
    form.addEventListener('submit', evento => {
        evento.preventDefault();
        const valor = lerValorBR(document.getElementById('nova-valor').value);
        if (isNaN(valor) || valor <= 0) {
            mostrarErro(t('comum.valor_invalido'));
            return;
        }
        const categoriaId = novaCategoria.value;
        const corpo = {
            descricao: document.getElementById('nova-descricao').value.trim(),
            amount: valor,
            dataGasto: calendarioNova.valor(),
            tipoTransacao: form.querySelector('input[name="nova-tipo"]:checked').value,
            tipoOrigem: novaOrigem.value,
            categoria: categoriaId ? { id: Number(categoriaId) } : null
        };

        const editando = manualEmEdicao;
        comBotaoOcupado(form.querySelector('button[type="submit"]'), async () => {
            let response = null;
            if (editando || offlineDesde === null) {
                try {
                    response = await apiFetch(editando ? `${API_URL}/${editando.id}` : API_URL, {
                        method: editando ? 'PUT' : 'POST',
                        headers: { 'Content-Type': 'application/json' },
                        body: JSON.stringify(corpo)
                    });
                } catch (erro) {
                    response = null;
                }
            }
            const semServidor = response === null || (response.status >= 502 && response.status <= 504);
            if (semServidor && editando) {
                mostrarErro(t('comum.sem_conexao'));
                return;
            }
            if (semServidor) {
                const naFila = await filaOffline.adicionar(corpo);
                transacoesGlobais = ordenarPorDataDesc([...transacoesGlobais, naFila]);
                fecharNova();
                mostrarAviso(t('offline.na_fila'), 'sucesso');
                irParaMesDa(naFila);
                return;
            }
            if (!response.ok) {
                mostrarErro(await response.text(), t(editando ? 'tr.erro_editar' : 'tr.erro_nova'));
                return;
            }
            const nova = await response.json();
            const outras = transacoesGlobais.filter(outra => !editando || outra.id !== editando.id);
            transacoesGlobais = ordenarPorDataDesc([...outras, nova]);
            fecharNova();
            const pagamento = nova.pagamentoId ? transacoesGlobais.find(outra => outra.id === nova.pagamentoId) : null;
            mostrarAviso(nova.pagamentoId
                ? t('tr.nova_ligada', { data: pagamento ? formatarData(pagamento.dataGasto) : '?' })
                : t(editando ? 'tr.editar_ok' : 'tr.nova_ok'), 'sucesso');
            irParaMesDa(nova);
        });
    });
}

function irParaMesDa(transacao) {
    const mesSelecionado = calendarioFiltro.valor();
    if (mesSelecionado && !transacao.dataGasto.startsWith(mesSelecionado)) {
        calendarioFiltro.definir(transacao.dataGasto.slice(0, 7));
    } else {
        aplicarFiltros();
    }
}

async function descartarDaFila(transacao) {
    if (!(await confirmarAcao(t('offline.confirmar_descartar', { descricao: transacao.descricao }), t('offline.descartar')))) return;
    await filaOffline.remover(transacao.idCliente);
    transacoesGlobais = transacoesGlobais.filter(outra => outra.idCliente !== transacao.idCliente);
    aplicarFiltros();
}

async function oferecerParaParecidas(transacao, categoria) {
    try {
        const resposta = await apiFetch(`${API_URL}/${transacao.id}/parecidas`);
        if (!resposta.ok) return;
        const { ids } = await resposta.json();
        if (!ids || ids.length === 0) return;

        const dados = { n: ids.length, descricao: transacao.descricao, categoria: categoria ? categoria.nomeCategoria : '' };
        const mensagem = categoria
            ? t(ids.length === 1 ? 'tr.parecidas_mudar_uma' : 'tr.parecidas_mudar_varias', dados)
            : t(ids.length === 1 ? 'tr.parecidas_tirar_uma' : 'tr.parecidas_tirar_varias', dados);
        const sim = await perguntar(mensagem,
            t(ids.length === 1 ? 'tr.parecidas_sim_uma' : 'tr.parecidas_sim_varias', dados),
            t('tr.parecidas_nao'), t('tr.parecidas_titulo'));
        if (!sim) return;

        const aplicar = await apiFetch(`${API_URL}/${transacao.id}/categoria/parecidas`, { method: 'PATCH' });
        if (!aplicar.ok) {
            mostrarErro(t('tr.erro_salvar'));
            return;
        }
        const mudaram = new Set((await aplicar.json()).ids);
        transacoesGlobais.forEach(outra => {
            if (mudaram.has(outra.id)) outra.categoria = categoria;
        });
        mostrarAviso(tQuantidade(mudaram.size, 'tr.parecidas_ok_uma', 'tr.parecidas_ok_varias'), 'sucesso');
        aplicarFiltros();
    } catch (erro) {
        console.error('Erro ao aplicar a categoria nas parecidas:', erro);
        mostrarErro(t('tr.erro_api'));
    }
}

async function apagarManual(transacao) {
    const pergunta = t('tr.confirmar_apagar_manual', { descricao: transacao.descricao, valor: formatarMoeda(transacao.amount) });
    if (!(await confirmarAcao(pergunta, t('tr.botao_apagar_manual')))) return;
    const response = await apiFetch(`${API_URL}/${transacao.id}`, { method: 'DELETE' });
    if (!response.ok) {
        mostrarErro(t('tr.erro_apagar_manual'));
        return;
    }
    transacoesGlobais = transacoesGlobais.filter(outra => outra.id !== transacao.id);
    mostrarAviso(t('tr.manual_apagada'), 'sucesso');
    aplicarFiltros();
}

const reviewModal = document.getElementById('reviewModal');

function abrirRevisao(transacao) {
    document.getElementById('review-id').value = transacao.id;
    document.getElementById('review-descricao').value = transacao.descricao;
    document.getElementById('review-valor').value = Number(transacao.amount).toLocaleString('pt-BR', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
    document.getElementById('review-data').value = transacao.dataGasto;

    const selectCategoria = document.getElementById('review-categoria');
    const categoriaAtual = transacao.categoria ? String(transacao.categoria.id) : '';
    selectCategoria.innerHTML = `<option value="">${t('comum.sem_categoria')}</option>` + categoriasGlobais.map(cat =>
        `<option value="${escaparHtml(cat.id)}" ${String(cat.id) === categoriaAtual ? 'selected' : ''}>${escaparHtml(cat.nomeCategoria)}</option>`
    ).join('');

    reviewModal.style.display = 'flex';
}

function fecharRevisao() {
    reviewModal.style.display = 'none';
}

function configurarRevisao() {
    document.getElementById('review-cancelar').addEventListener('click', fecharRevisao);

    const reviewForm = document.getElementById('review-form');
    reviewForm.addEventListener('submit', (e) => {
        e.preventDefault();
        const id = document.getElementById('review-id').value;

        const valor = lerValorBR(document.getElementById('review-valor').value);
        if (isNaN(valor)) {
            mostrarErro(t('comum.valor_invalido'));
            return;
        }
        const categoriaId = document.getElementById('review-categoria').value;

        comBotaoOcupado(reviewForm.querySelector('button[type="submit"]'), async () => {
            const response = await apiFetch(`${API_URL}/${id}/confirmar`, {
                method: 'PATCH',
                headers: { 'Content-Type': 'application/json' },
                body: JSON.stringify({
                    descricao: document.getElementById('review-descricao').value,
                    amount: valor,
                    dataGasto: document.getElementById('review-data').value,
                    categoriaId: categoriaId ? Number(categoriaId) : null
                })
            });

            if (!response.ok) {
                mostrarErro(await response.text(), t('tr.erro_confirmar'));
                return;
            }
            substituirTransacao(await response.json());
            fecharRevisao();
        });
    });

    const btnDescartar = document.getElementById('review-descartar');
    btnDescartar.addEventListener('click', async () => {
        if (btnDescartar.disabled) return;
        if (!(await confirmarAcao(t('tr.confirmar_descarte'), t('tr.botao_descartar')))) return;
        const id = Number(document.getElementById('review-id').value);
        await comBotaoOcupado(btnDescartar, async () => {
            const response = await apiFetch(`${API_URL}/${id}`, { method: 'DELETE' });
            if (!response.ok) {
                mostrarErro(t('tr.erro_descartar'));
                return;
            }
            transacoesGlobais = transacoesGlobais.filter(t => t.id !== id);
            fecharRevisao();
            aplicarFiltros();
        });
    });
}

function substituirTransacao(atualizada) {
    const index = transacoesGlobais.findIndex(t => t.id === atualizada.id);
    if (index !== -1) transacoesGlobais[index] = atualizada;
    transacoesGlobais = ordenarPorDataDesc(transacoesGlobais);
    aplicarFiltros();
}

const TIPOS_UPLOAD = {
    EXTRATO_PDF: 'tr.tipo_extrato_pdf',
    COMPROVANTE: 'tr.tipo_comprovante',
    NOTA_FISCAL: 'tr.tipo_nota'
};

function configurarUltimoUpload() {
    document.getElementById('btn-ultimo-upload').addEventListener('click', e => comBotaoOcupado(e.currentTarget, mostrarUltimoUpload));
    document.getElementById('btn-sair-upload').addEventListener('click', sairDoUltimoUpload);
    document.getElementById('btn-apagar-upload').addEventListener('click', e => comBotaoOcupado(e.currentTarget, apagarUltimoUpload));
}

async function mostrarUltimoUpload() {
    const response = await apiFetch(`${API_URL}/importacoes/ultima`);
    if (response.status === 204) {
        mostrarAviso(t('tr.nenhum_upload'));
        return;
    }
    if (!response.ok) {
        mostrarErro(t('tr.erro_ultimo_upload'));
        return;
    }

    const { importacao, transacoes } = await response.json();
    ultimoUpload = { importacao, ids: new Set(transacoes.map(t => t.id)) };

    const quando = new Date(importacao.criadaEm).toLocaleString(LOCALE_FORMATO, { dateStyle: 'short', timeStyle: 'short' });
    document.getElementById('banner-upload-titulo').textContent = importacao.nomeArquivo;
    document.getElementById('banner-upload-detalhe').textContent = t('tr.upload_detalhe', {
        tipo: TIPOS_UPLOAD[importacao.tipo] ? t(TIPOS_UPLOAD[importacao.tipo]) : importacao.tipo,
        quando,
        qtd: tQuantidade(transacoes.length, 'comum.transacao', 'comum.transacoes')
    });
    document.getElementById('banner-upload').hidden = false;
    aplicarFiltros();

    const primeira = document.querySelector('.linha-ultimo-upload');
    if (primeira) {
        primeira.scrollIntoView({ behavior: 'smooth', block: 'center' });
    } else if (transacoes.length > 0) {
        mostrarAviso(t('tr.upload_filtrado'));
    }
}

function sairDoUltimoUpload() {
    ultimoUpload = null;
    document.getElementById('banner-upload').hidden = true;
    aplicarFiltros();
}

async function apagarUltimoUpload() {
    if (!ultimoUpload) return;
    const { importacao, ids } = ultimoUpload;
    const confirmado = await confirmarAcao(
        t('tr.confirmar_apagar_upload', { arquivo: importacao.nomeArquivo, qtd: ids.size }),
        t('tr.botao_apagar_upload'));
    if (!confirmado) return;

    const response = await apiFetch(`${API_URL}/importacoes/${importacao.id}`, { method: 'DELETE' });
    if (!response.ok) {
        mostrarErro(t('tr.erro_apagar_upload'));
        return;
    }

    const { apagadas, reenviar } = await response.json();
    transacoesGlobais = transacoesGlobais.filter(t => !ids.has(t.id));
    sairDoUltimoUpload();
    mostrarAviso(tQuantidade(apagadas, 'tr.upload_apagado_um', 'tr.upload_apagado_varios'), 'sucesso');
    await avisarReenvio(reenviar);
}
