let dados = null;
let anoSelecionado = null;
let anosComDados = new Set();
let menuMes = null;

document.addEventListener('DOMContentLoaded', async () => {
    try {
        dados = await carregarDadosFinanceiros();
    } catch (erro) {
        console.error(erro);
        document.getElementById('rel-contagem').textContent = t('comum.erro_carregar_dados');
        document.getElementById('btn-exportar').disabled = true;
        return;
    }

    anosComDados = new Set(dados.transacoes.map(transacao => transacao.dataGasto.slice(0, 4)));

    const container = document.getElementById('seletor-ano');
    container.innerHTML = `
        <button type="button" class="seletor-botao" aria-haspopup="dialog" aria-expanded="false">
            <span class="calendario-texto"></span>
            <span class="calendario-icone" aria-hidden="true">📅</span>
        </button>`;
    const seletor = criarCalendario(container.querySelector('.seletor-botao'), ano => {
        anoSelecionado = ano;
        renderizar();
    }, { modo: 'ano', anoInicial: anoInicialDasTransacoes(dados.transacoes), anosComDados: () => anosComDados });

    configurarMesAMes();
    configurarFormatos();
    menuMes = criarMenuSelect(document.getElementById('rel-mes'), { seta: true, busca: true });
    document.getElementById('btn-exportar').addEventListener('click', evento => exportar(evento.currentTarget));

    const anoAtual = String(new Date().getFullYear());
    const maisRecente = [...anosComDados].sort().pop();
    seletor.definir(anosComDados.has(anoAtual) || !maisRecente ? anoAtual : maisRecente);
});

function renderizar() {
    const ano = anoSelecionado;
    const doAno = dados.transacoes.filter(transacao => transacao.dataGasto.startsWith(ano));
    const somadas = semFaturaDuplicada(apenasConfirmadas(dados.transacoes)).filter(transacao => transacao.dataGasto.startsWith(ano));
    const meses = resumoMesAMes(somadas, mesesDoRelatorio(doAno, ano));

    renderizarBalanco(ano, doAno, meses);
    renderizarCategorias(somadas);
    renderizarMesAMes(meses);

    preencherMeses(doAno);

    const exportar = document.getElementById('btn-exportar');
    const aviso = document.getElementById('rel-exportar-aviso');
    exportar.disabled = doAno.length === 0;
    aviso.hidden = doAno.length > 0;
    aviso.textContent = t('rel.sem_dados', { ano });
}

function renderizarBalanco(ano, doAno, meses) {
    const entrou = meses.reduce((total, mes) => total + mes.entrou, 0);
    const saiu = meses.reduce((total, mes) => total + mes.saiu, 0);
    const saldo = entrou - saiu;
    const ultimo = meses[meses.length - 1].mes;

    document.getElementById('rel-periodo').textContent = Number(ultimo.slice(5)) < 12
        ? t('dash.ano_ate', { ano, mes: nomeMesIdioma(Number(ultimo.slice(5)) - 1) })
        : ano;

    const saldoEl = document.getElementById('rel-saldo');
    saldoEl.classList.remove('saldo-positivo', 'saldo-negativo');
    saldoEl.textContent = formatarSaldo(saldo);
    if (saldo !== 0) saldoEl.classList.add(saldo > 0 ? 'saldo-positivo' : 'saldo-negativo');
    document.getElementById('rel-entrou-saiu').textContent =
        t('dash.entrou_saiu', { entrou: formatarMoeda(entrou), saiu: formatarMoeda(saiu) });

    const pendentes = doAno.filter(transacao => transacao.status === 'PENDENTE').length;
    let contagem = doAno.length === 0 ? t('rel.ano_vazio')
        : t(doAno.length === 1 ? 'comum.transacao' : 'comum.transacoes', { n: doAno.length });
    if (pendentes > 0) contagem += ' · ' + t(pendentes === 1 ? 'rel.pendente_um' : 'rel.pendentes', { n: pendentes });
    document.getElementById('rel-contagem').textContent = contagem;
}

function renderizarCategorias(somadas) {
    const lista = document.getElementById('rel-categorias');
    const grupos = gastosPorCategoria(somadas, dados.categorias);
    if (grupos.length === 0) {
        lista.innerHTML = `<p class="estado-vazio">${t('dash.sem_gastos_ano')}</p>`;
        return;
    }
    const maior = grupos[0].total;
    lista.innerHTML = grupos.map(grupo => `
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

function renderizarMesAMes(meses) {
    let totalEntrou = 0;
    let totalSaiu = 0;
    const linhas = meses.map(({ mes, entrou, saiu }) => {
        totalEntrou += entrou;
        totalSaiu += saiu;
        return linhaMesAMes(nomeMesIdioma(Number(mes.slice(5)) - 1), entrou, saiu, mes);
    });
    document.getElementById('rel-mes-a-mes').innerHTML =
        linhas.join('') + linhaMesAMes(t('dash.total'), totalEntrou, totalSaiu, null);
}

function linhaMesAMes(rotulo, entrou, saiu, mes) {
    const saldo = entrou - saiu;
    const vazio = entrou === 0 && saiu === 0;
    const classeSaldo = saldo > 0 ? 'amount-positive' : saldo < 0 ? 'amount-negative' : '';
    const atributos = mes
        ? `class="linha-mes${vazio ? ' linha-vazia' : ''}" data-mes="${mes}" tabindex="0" title="${t('rel.ver_transacoes_mes')}"`
        : 'class="linha-total"';
    return `
        <tr ${atributos}>
            <td>${escaparHtml(rotulo)}</td>
            <td>${formatarMoeda(entrou)}</td>
            <td>${formatarMoeda(saiu)}</td>
            <td class="${classeSaldo}">${formatarSaldo(saldo)}</td>
        </tr>`;
}

function configurarMesAMes() {
    const tbody = document.getElementById('rel-mes-a-mes');
    const abrir = linha => {
        if (linha) window.location.href = `transactions.html?mes=${linha.dataset.mes}`;
    };
    tbody.addEventListener('click', evento => abrir(evento.target.closest('tr[data-mes]')));
    tbody.addEventListener('keydown', evento => {
        if (evento.key === 'Enter') abrir(evento.target.closest('tr[data-mes]'));
    });
}

function preencherMeses(doAno) {
    const select = document.getElementById('rel-mes');
    const anterior = select.value;
    const meses = [...new Set(doAno.map(transacao => transacao.dataGasto.slice(0, 7)))].sort().reverse();
    select.innerHTML = meses.map(mes =>
        `<option value="${mes}">${escaparHtml(nomeMesIdioma(Number(mes.slice(5)) - 1))}</option>`).join('');
    if (meses.includes(anterior)) select.value = anterior;
    menuMes.atualizar();
}

function periodoEscolhido() {
    return document.querySelector('.rel-formato.selecionado[data-periodo]').dataset.periodo;
}

function configurarFormatos() {
    document.querySelectorAll('.rel-formatos').forEach(grupo => {
        const opcoes = grupo.querySelectorAll('.rel-formato');
        opcoes.forEach(opcao => opcao.addEventListener('click', () => {
            opcoes.forEach(outra => {
                const marcada = outra === opcao;
                outra.classList.toggle('selecionado', marcada);
                outra.setAttribute('aria-checked', String(marcada));
            });
            if (opcao.dataset.periodo) document.getElementById('rel-mes-escolha').hidden = opcao.dataset.periodo !== 'mes';
        }));
    });
}

async function exportar(botao) {
    const ano = anoSelecionado;
    const formato = document.querySelector('.rel-formato.selecionado[data-formato]').dataset.formato;
    const mes = periodoEscolhido() === 'mes' ? document.getElementById('rel-mes').value : null;
    if (periodoEscolhido() === 'mes' && !mes) return;
    const parametroMes = mes ? `&mes=${Number(mes.slice(5))}` : '';
    const nomeMes = mes ? t('rel.mes_ano', { mes: nomeMesIdioma(Number(mes.slice(5)) - 1), ano }) : null;
    await comBotaoOcupado(botao, async () => {
        botao.textContent = t('rel.gerando');
        try {
            const resposta = await apiFetch(`/api/transacoes/relatorio-anual?ano=${encodeURIComponent(ano)}${parametroMes}&formato=${formato}`,
                { signal: AbortSignal.timeout(60000) });
            if (!resposta.ok) {
                mostrarErro((await resposta.text()) || t('rel.erro_exportar'));
                return;
            }
            const arquivo = await resposta.blob();
            const endereco = URL.createObjectURL(arquivo);
            const link = document.createElement('a');
            link.href = endereco;
            link.download = `${mes ? t('rel.nome_arquivo_mensal', { mes }) : t('rel.nome_arquivo', { ano })}.${formato}`;
            document.body.appendChild(link);
            link.click();
            link.remove();
            setTimeout(() => URL.revokeObjectURL(endereco), 10000);
            mostrarAviso(mes ? t('rel.exportado_mes', { mes: nomeMes }) : t('rel.exportado', { ano }), 'sucesso');
        } finally {
            botao.textContent = t('rel.exportar');
        }
    });
}
