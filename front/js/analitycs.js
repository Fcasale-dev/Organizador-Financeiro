let dados = null;
let confirmadas = [];
let mesSelecionado = null;
let barraSelecionada = null;
let mesDasCategorias = null;

const ehAno = periodo => periodo.length === 4;

const selectPeriodo = document.getElementById('periodo-grafico');
const selectAnoGrafico = document.getElementById('ano-grafico');
let menuAno = null;
let menuPeriodo = null;

document.addEventListener('DOMContentLoaded', async () => {
    try {
        dados = await carregarDadosFinanceiros();
    } catch (erro) {
        console.error(erro);
        document.getElementById('grafico-barras').innerHTML = `<p class="estado-vazio">${t('comum.erro_carregar_dados')}</p>`;
        return;
    }

    confirmadas = semFaturaDuplicada(apenasConfirmadas(dados.transacoes));
    mesSelecionado = criarSeletorDeMes(document.getElementById('seletor-periodo'), dados.transacoes, (periodo) => {
        if (periodo.slice(0, 4) !== selectAnoGrafico.value) {
            selectAnoGrafico.value = periodo.slice(0, 4);
            menuAno.atualizar();
        }
        mesSelecionado = periodo;
        barraSelecionada = ehAno(periodo) ? null : periodo;
        renderizar();
    }, { permitirAno: true }).valor();
    barraSelecionada = mesSelecionado;
    montarOpcoesAno();
    montarOpcoesPeriodo();
    menuAno = criarMenuSelect(selectAnoGrafico);
    menuPeriodo = criarMenuSelect(selectPeriodo);
    selectPeriodo.addEventListener('change', () => renderizarGrafico());
    selectAnoGrafico.addEventListener('change', () => renderizarGrafico());

    document.getElementById('grafico-barras').addEventListener('click', (evento) => {
        const barra = evento.target.closest('.chart-bar-wrapper');
        if (!barra) return;
        const mes = barra.dataset.mes;
        mesDasCategorias = mesDasCategorias === mes ? null : mes;
        barraSelecionada = mes;
        renderizarGrafico({ manterScroll: true });
    });

    document.getElementById('fechar-categorias-mes').addEventListener('click', () => {
        mesDasCategorias = null;
        renderizarGrafico({ manterScroll: true });
    });

    renderizar();
});

function renderizar() {
    const visaoAno = ehAno(mesSelecionado);
    const doPeriodo = visaoAno
        ? confirmadas.filter(t => t.dataGasto.startsWith(mesSelecionado))
        : doMes(confirmadas, mesSelecionado);

    selectAnoGrafico.closest('.select-wrapper').hidden = visaoAno;

    document.getElementById('evolucao-titulo').textContent =
        visaoAno ? t('ana.evolucao_ano', { ano: mesSelecionado }) : t('ana.evolucao');
    document.getElementById('evolucao-sub').textContent =
        visaoAno ? t('ana.evolucao_sub_ano', { ano: mesSelecionado }) : t('ana.evolucao_sub');
    document.getElementById('label-saldo').textContent = t(visaoAno ? 'ana.saldo_ano' : 'ana.saldo');
    document.getElementById('label-maior').textContent = t(visaoAno ? 'ana.maior_gasto_ano' : 'ana.maior_gasto');
    document.getElementById('label-media').textContent = t(visaoAno ? 'ana.media_diaria_ano' : 'ana.media_diaria');

    renderizarEstatisticas(doPeriodo);
    renderizarGrafico();
    renderizarDistribuicao(doPeriodo);
}

function diasDoPeriodo(periodo) {
    const hoje = new Date();
    if (ehAno(periodo)) {
        const ano = Number(periodo);
        if (ano === hoje.getFullYear()) {
            return Math.round((new Date(ano, hoje.getMonth(), hoje.getDate()) - new Date(ano, 0, 1)) / 86400000) + 1;
        }
        return (new Date(ano + 1, 0, 1) - new Date(ano, 0, 1)) / 86400000;
    }
    return periodo === mesAtual() ? hoje.getDate() : diasNoMes(periodo);
}

function renderizarEstatisticas(transacoesDoMes) {
    const totalSaidas = somar(saidas(transacoesDoMes));
    const saldo = somar(entradas(transacoesDoMes)) - totalSaidas;

    const saldoEl = document.getElementById('stat-saldo');
    saldoEl.textContent = formatarMoeda(saldo);
    saldoEl.className = saldo < 0 ? 'text-danger' : (saldo > 0 ? 'text-success' : '');
    const icone = document.getElementById('saldo-icone');
    icone.textContent = saldo < 0 ? '↓' : '↑';
    icone.className = 'stat-icon ' + (saldo < 0 ? 'text-danger' : 'text-success');

    const maior = apenasGastos(transacoesDoMes).reduce((max, t) => !max || Number(t.amount) > Number(max.amount) ? t : max, null);
    document.getElementById('stat-maior').textContent = formatarMoeda(maior ? Number(maior.amount) : 0);
    document.getElementById('stat-maior-descricao').textContent = maior ? maior.descricao : '';

    document.getElementById('stat-media').textContent = formatarMoeda(totalSaidas / diasDoPeriodo(mesSelecionado));
}

function montarOpcoesAno() {
    const anoAtual = new Date().getFullYear();
    for (let ano = anoAtual; ano >= anoInicialDasTransacoes(dados.transacoes); ano--) {
        selectAnoGrafico.add(new Option(String(ano), String(ano)));
    }
    selectAnoGrafico.value = mesSelecionado.slice(0, 4);
}

function montarOpcoesPeriodo() {
    selectPeriodo.innerHTML = `
        <option value="ano">${t('ana.periodo_ano')}</option>
        <option value="1">${t('ana.periodo_s1')}</option>
        <option value="2">${t('ana.periodo_s2')}</option>`;
}

function renderizarGrafico({ manterScroll = false } = {}) {
    const ano = selectAnoGrafico.value;
    const parte = selectPeriodo.value;
    const hoje = new Date();

    const ultimoMes = Number(ano) === hoje.getFullYear() ? hoje.getMonth() : 11;
    const indices = (parte === '1' ? [0, 1, 2, 3, 4, 5]
        : parte === '2' ? [6, 7, 8, 9, 10, 11]
        : [0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11]).filter(i => i <= ultimoMes);

    const container = document.getElementById('grafico-barras');
    const grafico = container.closest('.css-bar-chart');
    const scrollAntes = grafico ? grafico.scrollLeft : 0;

    const meses = indices.map(i => {
        const mes = `${ano}-${String(i + 1).padStart(2, '0')}`;
        const doMesAtual = doMes(confirmadas, mes);
        return {
            mes,
            rotulo: nomeMesIdioma(i, true),
            entradas: somar(entradas(doMesAtual)),
            saidas: somar(saidas(doMesAtual))
        };
    });

    const maior = Math.max(...meses.map(m => Math.max(m.entradas, m.saidas)));
    const detalhe = document.getElementById('detalhe-barra');

    container.classList.toggle('yearly', parte === 'ano' && maior > 0);
    if (!(maior > 0)) {
        container.innerHTML = `<p class="estado-vazio">${t('ana.sem_gastos_periodo')}</p>`;
        detalhe.innerHTML = '';
        renderizarCategoriasDoMes(null);
        return;
    }

    const altura = valor => (valor > 0 ? Math.max((valor / maior) * 100, 2) : 0);
    container.innerHTML = meses.map(m => {
        const negativo = m.saidas > m.entradas;
        const atual = m.mes === mesSelecionado;
        const dica = t('ana.dica_barra', {
            mes: `${m.rotulo}/${ano}`, entradas: formatarMoeda(m.entradas), saidas: formatarMoeda(m.saidas)
        });
        const selecionada = m.mes === barraSelecionada;
        return `
            <button type="button" class="chart-bar-wrapper ${selecionada ? 'selecionada' : ''}" data-mes="${m.mes}"
                    title="${escaparHtml(dica)}" aria-label="${escaparHtml(dica)}" aria-pressed="${selecionada}">
                <div class="bar-par">
                    <div class="bar-fill bar-entrada" style="height: ${altura(m.entradas)}%;"></div>
                    <div class="bar-fill bar-saida ${negativo ? 'alert' : ''}" style="height: ${altura(m.saidas)}%;"></div>
                </div>
                <span class="bar-label ${atual ? 'current' : ''}">${m.rotulo}</span>
            </button>
        `;
    }).join('');

    renderizarDetalheBarra(meses.find(m => m.mes === barraSelecionada), ano);
    renderizarCategoriasDoMes(meses.find(m => m.mes === mesDasCategorias));

    if (!grafico) return;
    if (manterScroll) {
        grafico.scrollLeft = scrollAntes;
        return;
    }
    const coluna = container.querySelector('.chart-bar-wrapper.selecionada')
        || container.querySelector('.bar-label.current')?.closest('.chart-bar-wrapper');
    if (coluna) grafico.scrollLeft = coluna.offsetLeft - (grafico.clientWidth - coluna.offsetWidth) / 2;
}

function renderizarDetalheBarra(m, ano) {
    const detalhe = document.getElementById('detalhe-barra');
    if (!m) {
        detalhe.innerHTML = `<span class="detalhe-dica">${t('ana.toque_barra')}</span>`;
        return;
    }
    const saldo = m.entradas - m.saidas;
    const classe = saldo > 0 ? 'text-success' : (saldo < 0 ? 'text-danger' : '');
    const sinal = saldo > 0 ? '+' : '';
    detalhe.innerHTML = `
        <strong class="detalhe-mes">${escaparHtml(`${m.rotulo}/${ano}`)}</strong>
        <span>${t('ana.detalhe_entrou')} <b>${formatarMoeda(m.entradas)}</b></span>
        <span>${t('ana.detalhe_saiu')} <b>${formatarMoeda(m.saidas)}</b></span>
        <span class="detalhe-saldo">${t('ana.detalhe_saldo')} <b class="${classe}">${sinal}${formatarMoeda(saldo)}</b></span>`;
}

function renderizarDistribuicao(transacoesDoMes) {
    const visaoAno = ehAno(mesSelecionado);
    document.getElementById('distribuicao-subtitulo').textContent =
        t('ana.distribuicao_sub', { mes: visaoAno ? mesSelecionado : nomeDoMes(mesSelecionado) });
    const barra = document.getElementById('distribuicao-barra');
    const legenda = document.getElementById('distribuicao-legenda');

    const grupos = gastosPorCategoria(transacoesDoMes, dados.categorias);
    const total = grupos.reduce((soma, g) => soma + g.total, 0);
    if (total === 0) {
        barra.innerHTML = '';
        legenda.innerHTML = `<p class="estado-vazio">${t(visaoAno ? 'dash.sem_gastos_ano' : 'dash.sem_gastos_mes')}</p>`;
        return;
    }

    let fatias = grupos.slice(0, 4);
    if (grupos.length > 4) {
        const resto = grupos.slice(4).reduce((soma, g) => soma + g.total, 0);
        fatias.push({ nome: t('ana.outros'), cor: COR_SEM_CATEGORIA, total: resto });
    }

    barra.innerHTML = fatias.map(f =>
        `<div class="segment" style="width: ${(f.total / total) * 100}%; background-color: ${corSegura(f.cor)}" title="${escaparHtml(f.nome)}: ${formatarMoeda(f.total)}"></div>`
    ).join('');

    legenda.innerHTML = fatias.map(f => `
        <div class="share-legend-item">
            <span class="legend-dot" style="background-color: ${corSegura(f.cor)}"></span>
            <span class="legend-name">${escaparHtml(f.nome)}</span>
            <span class="legend-valor">${formatarMoeda(f.total)}</span>
            <span class="legend-pct">${Math.round((f.total / total) * 100)}%</span>
        </div>
    `).join('');
}

function renderizarCategoriasDoMes(m) {
    const card = document.getElementById('categorias-do-mes');
    card.hidden = !m;
    if (!m) return;

    document.getElementById('categorias-mes-titulo').textContent =
        t('ana.categorias_mes', { mes: `${m.rotulo}/${m.mes.slice(0, 4)}` });
    const lista = document.getElementById('categorias-mes-lista');
    const grupos = gastosPorCategoria(doMes(confirmadas, m.mes), dados.categorias);
    if (grupos.length === 0) {
        lista.innerHTML = `<p class="estado-vazio">${t('ana.categorias_mes_vazio')}</p>`;
        return;
    }
    const visiveis = grupos.slice(0, 5);
    if (grupos.length > 5) {
        const resto = grupos.slice(5);
        visiveis.push({
            nome: `${t('ana.outros')} (${resto.length})`,
            cor: COR_SEM_CATEGORIA,
            total: resto.reduce((soma, g) => soma + g.total, 0)
        });
    }
    const maior = Math.max(...visiveis.map(g => g.total));
    lista.innerHTML = visiveis.map(grupo => `
        <div class="category-item">
            <div class="category-info">
                <span class="category-dot" style="background-color: ${corSegura(grupo.cor)}"></span>
                <span class="category-name">${escaparHtml(grupo.nome)}</span>
                <span class="category-amount">${formatarMoeda(grupo.total)}</span>
            </div>
            <div class="mini-progress">
                <div class="bar" style="width: ${(grupo.total / maior) * 100}%;"></div>
            </div>
        </div>
    `).join('');
}
