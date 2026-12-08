let dados = null;
let mesSelecionado = null;
let seletor = null;

let origemAno = null;
let mesAbertoDaTabela = null;

const ehAno = periodo => periodo.length === 4;

document.addEventListener('DOMContentLoaded', async () => {
    try {
        dados = await carregarDadosFinanceiros();
    } catch (erro) {
        console.error(erro);
        document.getElementById('budget-mensagem').textContent = t('comum.erro_carregar_dados');
        return;
    }
    dados.orcamentos = await carregarOrcamentos();

    seletor = criarSeletorDeMes(document.getElementById('seletor-periodo'), dados.transacoes, (periodo) => {
        mesSelecionado = periodo;
        renderizar();
    }, { permitirAno: true });
    mesSelecionado = seletor.valor();

    configurarOrcamento();
    configurarMesAMes();
    document.getElementById('btn-voltar-ano').addEventListener('click', voltarParaAno);
    document.getElementById('btn-revisar').addEventListener('click', () => {
        window.location.href = 'transactions.html?status=pendente';
    });
    renderizarUltimoUpload();

    renderizar();
});

async function carregarOrcamentos() {
    try {
        const response = await apiFetch('/api/usuarios/me/orcamentos');
        if (!response.ok) throw new Error(`Status ${response.status}`);
        return await response.json();
    } catch (erro) {
        console.error('Erro ao carregar os orçamentos:', erro);
        return [];
    }
}

function renderizar() {
    const confirmadas = apenasConfirmadas(dados.transacoes);

    const semDuplicadas = semFaturaDuplicada(confirmadas);
    const visaoAno = ehAno(mesSelecionado);

    document.getElementById('activity-card').hidden = visaoAno;
    document.getElementById('mes-a-mes-card').hidden = !visaoAno;
    document.getElementById('dash-subtitulo').textContent = t(visaoAno ? 'dash.subtitulo_ano' : 'dash.subtitulo');
    document.getElementById('viloes-titulo').textContent = t(visaoAno ? 'dash.viloes_ano' : 'dash.viloes');
    document.getElementById('viloes-sub').textContent = t(visaoAno ? 'dash.viloes_sub_ano' : 'dash.viloes_sub');

    if (visaoAno || !origemAno || !mesSelecionado.startsWith(origemAno)) origemAno = null;
    const btnVoltar = document.getElementById('btn-voltar-ano');
    btnVoltar.hidden = !origemAno;
    if (origemAno) btnVoltar.textContent = t('dash.voltar_ano', { ano: origemAno });

    renderizarPendentes();
    if (visaoAno) {
        const doAno = semDuplicadas.filter(t => t.dataGasto.startsWith(mesSelecionado));
        renderizarBalancoAno(semDuplicadas);
        renderizarViloes(doAno, 'dash.sem_gastos_ano');
        renderizarMesAMes(semDuplicadas);
        return;
    }

    const doMesSelecionado = doMes(semDuplicadas, mesSelecionado);
    renderizarOrcamento(doMesSelecionado);
    renderizarViloes(doMesSelecionado, 'dash.sem_gastos_mes');
    renderizarAtividade(confirmadas);
}

function renderizarOrcamento(transacoesDoMes) {
    const card = document.getElementById('budget-card');
    const passado = mesSelecionado < mesAtual();
    const orcamento = calcularOrcamento(dados.orcamentos, dados.categorias, mesSelecionado);

    document.getElementById('budget-titulo').textContent = t(passado ? 'dash.balanco' : 'dash.orcamento');
    document.getElementById('budget-mes').textContent = nomeDoMes(mesSelecionado);
    card.classList.remove('alert-danger', 'alert-warning');
    document.getElementById('budget-gasto').classList.remove('saldo-positivo', 'saldo-negativo');

    document.getElementById('btn-editar-orcamento').hidden = passado;
    if (passado) document.getElementById('form-orcamento').hidden = true;
    document.getElementById('budget-resumo').hidden = !passado;

    if (passado) {
        renderizarBalancoPassado(transacoesDoMes, orcamento);
    } else {
        renderizarOrcamentoAtual(transacoesDoMes, orcamento);
    }
}

function renderizarOrcamentoAtual(transacoesDoMes, orcamento) {
    const card = document.getElementById('budget-card');
    const gasto = somar(saidas(transacoesDoMes));
    document.getElementById('budget-gasto').textContent = formatarMoeda(gasto);

    const limiteEl = document.getElementById('budget-limite');
    const barra = document.getElementById('budget-barra');
    const mensagem = document.getElementById('budget-mensagem');

    if (orcamento.origem === 'nenhum') {
        limiteEl.textContent = t('dash.sem_orcamento');
        barra.style.width = '0%';
        mensagem.textContent = t('dash.sem_orcamento_dica');
        return;
    }

    limiteEl.textContent = t(orcamento.origem === 'categorias' ? 'dash.de_valor_categorias' : 'dash.de_valor_definido',
        { valor: formatarMoeda(orcamento.valor) });

    const percentual = orcamento.valor > 0 ? (gasto / orcamento.valor) * 100 : 100;
    barra.style.width = `${Math.min(percentual, 100)}%`;

    if (percentual >= 100) {
        card.classList.add('alert-danger');
        mensagem.textContent = gasto > orcamento.valor
            ? t('dash.extrapolou', { valor: formatarMoeda(gasto - orcamento.valor) })
            : t('dash.atingiu');
    } else if (percentual >= 80) {
        card.classList.add('alert-warning');
        mensagem.textContent = t('dash.atencao', { pct: Math.round(percentual), valor: formatarMoeda(orcamento.valor - gasto) });
    } else {
        mensagem.textContent = t('dash.restam', { valor: formatarMoeda(orcamento.valor - gasto), pct: Math.round(percentual) });
    }
}

function renderizarBalancoPassado(transacoesDoMes, orcamento) {
    const card = document.getElementById('budget-card');
    const entrou = somar(entradas(transacoesDoMes));
    const saiu = somar(saidas(transacoesDoMes));
    const saldo = entrou - saiu;

    const saldoEl = document.getElementById('budget-gasto');
    saldoEl.textContent = (saldo > 0 ? '+' : '') + formatarMoeda(saldo);
    if (saldo !== 0) saldoEl.classList.add(saldo > 0 ? 'saldo-positivo' : 'saldo-negativo');
    document.getElementById('budget-limite').textContent = t('dash.saldo_do_mes');
    document.getElementById('budget-resumo').textContent =
        t('dash.entrou_saiu', { entrou: formatarMoeda(entrou), saiu: formatarMoeda(saiu) });

    const barra = document.getElementById('budget-barra');
    const mensagem = document.getElementById('budget-mensagem');

    if (orcamento.origem === 'usuario') {
        const percentual = orcamento.valor > 0 ? (saiu / orcamento.valor) * 100 : (saiu > 0 ? 100 : 0);
        barra.style.width = `${Math.min(percentual, 100)}%`;
        if (saiu > orcamento.valor) {
            card.classList.add('alert-danger');
            mensagem.textContent = t('dash.passado_estourou',
                { orcamento: formatarMoeda(orcamento.valor), valor: formatarMoeda(saiu - orcamento.valor) });
        } else {
            if (percentual >= 80) card.classList.add('alert-warning');
            mensagem.textContent = t('dash.passado_dentro',
                { orcamento: formatarMoeda(orcamento.valor), pct: Math.round(percentual), valor: formatarMoeda(orcamento.valor - saiu) });
        }
        return;
    }

    if (entrou === 0 && saiu === 0) {
        barra.style.width = '0%';
        mensagem.textContent = t('dash.sem_movimento');
        return;
    }

    const percentual = entrou > 0 ? (saiu / entrou) * 100 : 100;
    barra.style.width = `${Math.min(percentual, 100)}%`;
    if (saldo < 0) {
        card.classList.add('alert-danger');
        mensagem.textContent = t('dash.passado_negativo', { valor: formatarMoeda(-saldo) });
    } else {
        mensagem.textContent = t('dash.passado_gastou_pct', { pct: Math.round(percentual) });
    }
}

function configurarOrcamento() {
    const botao = document.getElementById('btn-editar-orcamento');
    const form = document.getElementById('form-orcamento');
    const input = document.getElementById('input-orcamento');

    botao.addEventListener('click', () => {
        form.hidden = !form.hidden;
        const atual = calcularOrcamento(dados.orcamentos, dados.categorias, mesAtual());
        input.value = atual.origem === 'usuario'
            ? new Intl.NumberFormat('pt-BR', { minimumFractionDigits: 0, maximumFractionDigits: 2 }).format(Number(atual.valor))
            : '';
        if (!form.hidden) input.focus();
    });

    mascararValorBR(input);

    form.addEventListener('submit', async (e) => {
        e.preventDefault();

        const valor = lerValorBR(input.value);
        if (isNaN(valor)) {
            mostrarErro(t('dash.valor_invalido'));
            return;
        }
        await salvarOrcamento(valor, form.querySelector('button[type="submit"]'));
    });

    const btnUsarCategorias = document.getElementById('btn-usar-categorias');
    btnUsarCategorias.addEventListener('click', () => salvarOrcamento(null, btnUsarCategorias));
}

async function salvarOrcamento(valor, botao) {
    await comBotaoOcupado(botao, async () => {
        const response = await apiFetch('/api/usuarios/me/orcamento', {
            method: 'PUT',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ valor })
        });
        if (!response.ok) {
            mostrarErro(await response.text(), t('dash.erro_orcamento'));
            return;
        }
        dados.orcamentos = await response.json();
        document.getElementById('form-orcamento').hidden = true;
        renderizar();
    });
}

function renderizarBalancoAno(transacoes) {
    const ano = mesSelecionado;
    const card = document.getElementById('budget-card');
    const meses = mesesDoAno(ano);
    const doAno = transacoes.filter(t => t.dataGasto.startsWith(ano));
    const entrou = somar(entradas(doAno));
    const saiu = somar(saidas(doAno));
    const saldo = entrou - saiu;

    let limite = 0;
    let gastoComOrcamento = 0;
    let mesesComOrcamento = 0;
    meses.forEach(mes => {
        const orcamento = calcularOrcamento(dados.orcamentos, dados.categorias, mes);
        if (orcamento.origem === 'nenhum') return;
        mesesComOrcamento++;
        limite += orcamento.valor;
        gastoComOrcamento += somar(saidas(doMes(transacoes, mes)));
    });

    document.getElementById('budget-titulo').textContent = t('dash.balanco_ano');
    document.getElementById('budget-mes').textContent = Number(ano) === new Date().getFullYear()
        ? t('dash.ano_ate', { ano, mes: nomeMesIdioma(new Date().getMonth()) })
        : ano;
    card.classList.remove('alert-danger', 'alert-warning');
    document.getElementById('btn-editar-orcamento').hidden = true;
    document.getElementById('form-orcamento').hidden = true;

    const saldoEl = document.getElementById('budget-gasto');
    saldoEl.classList.remove('saldo-positivo', 'saldo-negativo');
    saldoEl.textContent = formatarSaldo(saldo);
    if (saldo !== 0) saldoEl.classList.add(saldo > 0 ? 'saldo-positivo' : 'saldo-negativo');
    document.getElementById('budget-limite').textContent = t('dash.saldo_do_ano');
    const resumo = document.getElementById('budget-resumo');
    resumo.hidden = false;
    resumo.textContent = t('dash.entrou_saiu', { entrou: formatarMoeda(entrou), saiu: formatarMoeda(saiu) });

    const barra = document.getElementById('budget-barra');
    const mensagem = document.getElementById('budget-mensagem');

    if (mesesComOrcamento > 0) {
        const percentual = limite > 0 ? (gastoComOrcamento / limite) * 100 : (gastoComOrcamento > 0 ? 100 : 0);
        barra.style.width = `${Math.min(percentual, 100)}%`;
        const base = { limite: formatarMoeda(limite), n: mesesComOrcamento, total: meses.length };
        if (gastoComOrcamento > limite) {
            card.classList.add('alert-danger');
            mensagem.textContent = t('dash.ano_estourou', { ...base, valor: formatarMoeda(gastoComOrcamento - limite) });
        } else {
            if (percentual >= 80) card.classList.add('alert-warning');
            mensagem.textContent = t('dash.ano_dentro', { ...base, pct: Math.round(percentual), valor: formatarMoeda(limite - gastoComOrcamento) });
        }
        return;
    }

    if (entrou === 0 && saiu === 0) {
        barra.style.width = '0%';
        mensagem.textContent = t('dash.ano_sem_movimento');
        return;
    }

    const percentual = entrou > 0 ? (saiu / entrou) * 100 : 100;
    barra.style.width = `${Math.min(percentual, 100)}%`;
    if (saldo < 0) {
        card.classList.add('alert-danger');
        mensagem.textContent = t('dash.ano_negativo', { valor: formatarMoeda(-saldo) });
    } else {
        mensagem.textContent = t('dash.ano_gastou_pct', { pct: Math.round(percentual) });
    }
}

function renderizarPendentes() {
    const quantidade = dados.transacoes.filter(transacao => transacao.status === 'PENDENTE').length;
    document.getElementById('pendentes-qtd').textContent = quantidade;
    document.getElementById('pendentes-texto').textContent = quantidade === 0
        ? t('dash.pendentes_zero')
        : t(quantidade === 1 ? 'dash.pendentes_um' : 'dash.pendentes_varios');
    document.getElementById('btn-revisar').disabled = quantidade === 0;
}

function renderizarViloes(transacoesDoPeriodo, chaveVazio) {
    const lista = document.getElementById('viloes-lista');
    const grupos = gastosPorCategoria(transacoesDoPeriodo, dados.categorias).slice(0, 3);

    const visaoAno = ehAno(mesSelecionado);

    if (grupos.length === 0) {
        lista.innerHTML = `<p class="estado-vazio">${t(chaveVazio)}</p>`;
        return;
    }

    const maior = grupos[0].total;
    lista.innerHTML = grupos.map(g => {
        const estourou = !visaoAno && g.limite > 0 && g.total > g.limite;
        return `
            <div class="category-item">
                <div class="category-info">
                    <span class="category-dot" style="background-color: ${g.cor}"></span>
                    <span class="category-name">${escaparHtml(g.nome)}</span>
                    <span class="category-amount">${formatarMoeda(g.total)}</span>
                </div>
                <div class="mini-progress">
                    <div class="bar ${estourou ? 'text-danger' : ''}" style="width: ${(g.total / maior) * 100}%;"></div>
                </div>
            </div>
        `;
    }).join('');
}

function renderizarAtividade(confirmadas) {
    const tbody = document.getElementById('atividade-lista');
    document.getElementById('atividade-titulo').textContent =
        t('dash.movimentacoes', { mes: nomeMesIdioma(Number(mesSelecionado.slice(5)) - 1) });
    document.getElementById('atividade-ver-todas').href = `transactions.html?mes=${mesSelecionado}`;

    const recentes = doMes(confirmadas, mesSelecionado)
        .sort((a, b) => a.dataGasto === b.dataGasto ? b.id - a.id : (a.dataGasto < b.dataGasto ? 1 : -1))
        .slice(0, 5);

    if (recentes.length === 0) {
        const vazio = dados.transacoes.length === 0 ? 'dash.sem_transacoes' : 'dash.sem_movimento';
        tbody.innerHTML = `<tr><td colspan="4" class="estado-vazio">${t(vazio)}</td></tr>`;
        return;
    }

    tbody.innerHTML = recentes.map(transacao => {
        const eSaida = transacao.tipoTransacao === 'SAIDA';
        const categoria = transacao.categoria ? dados.categorias.find(c => c.id === transacao.categoria.id) : null;
        const tag = categoria
            ? `<span class="table-tag tag-categoria" style="--cor-categoria: ${corSegura(categoria.corHex)}; color: ${corTextoSobre(categoria.corHex)}">${escaparHtml(categoria.nomeCategoria)}</span>`
            : `<span class="table-tag tag-sem-categoria">${t('comum.sem_categoria')}</span>`;
        return `
            <tr>
                <td>${formatarData(transacao.dataGasto)}</td>
                <td>${escaparHtml(transacao.descricao)}</td>
                <td>${tag}</td>
                <td class="${eSaida ? 'amount-negative' : 'amount-positive'}">${eSaida ? '-' : '+'}${formatarMoeda(transacao.amount)}</td>
            </tr>
        `;
    }).join('');
}

function renderizarMesAMes(transacoes) {
    const tbody = document.getElementById('mes-a-mes-lista');
    let totalEntrou = 0;
    let totalSaiu = 0;

    const linhas = resumoMesAMes(transacoes, mesesDoAno(mesSelecionado)).map(({ mes, entrou, saiu }) => {
        totalEntrou += entrou;
        totalSaiu += saiu;
        return linhaMesAMes(nomeMesIdioma(Number(mes.slice(5)) - 1), entrou, saiu, mes);
    });

    tbody.innerHTML = linhas.join('') + linhaMesAMes(t('dash.total'), totalEntrou, totalSaiu, null);
}

function linhaMesAMes(rotulo, entrou, saiu, mes) {
    const saldo = entrou - saiu;
    const vazio = entrou === 0 && saiu === 0;
    const classeSaldo = saldo > 0 ? 'amount-positive' : saldo < 0 ? 'amount-negative' : '';
    const atributos = mes
        ? `class="linha-mes${vazio ? ' linha-vazia' : ''}" data-mes="${mes}" tabindex="0" title="${t('dash.mes_a_mes_abrir')}"`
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
    const tbody = document.getElementById('mes-a-mes-lista');
    const abrir = linha => {
        if (!linha) return;
        const ano = mesSelecionado;
        seletor.definir(linha.dataset.mes);
        origemAno = ano;
        mesAbertoDaTabela = linha.dataset.mes;
        renderizar();
        window.scrollTo({ top: 0, behavior: 'smooth' });
    };
    tbody.addEventListener('click', e => abrir(e.target.closest('tr[data-mes]')));
    tbody.addEventListener('keydown', e => {
        if (e.key === 'Enter') abrir(e.target.closest('tr[data-mes]'));
    });
}

function voltarParaAno() {
    const mesVisto = mesAbertoDaTabela;
    seletor.definir(origemAno);
    const linha = mesVisto && document.querySelector(`#mes-a-mes-lista tr[data-mes="${mesVisto}"]`);
    if (!linha) return;
    document.getElementById('mes-a-mes-card').scrollIntoView({ behavior: 'smooth', block: 'center' });
    linha.classList.add('linha-destaque');
    linha.focus({ preventScroll: true });
    setTimeout(() => linha.classList.remove('linha-destaque'), 2000);
}

const TIPOS_UPLOAD_DASH = {
    EXTRATO_PDF: 'tr.tipo_extrato_pdf',
    COMPROVANTE: 'tr.tipo_comprovante',
    NOTA_FISCAL: 'tr.tipo_nota'
};

async function renderizarUltimoUpload() {
    const linha = document.getElementById('ultimo-upload');
    try {
        const response = await apiFetch('/api/transacoes/importacoes/ultima');
        if (response.status === 204) {
            linha.textContent = t('dash.sem_upload');
            linha.href = 'upload.html';
            linha.hidden = false;
            return;
        }
        if (!response.ok) throw new Error(`Status ${response.status}`);
        const { importacao, transacoes } = await response.json();
        linha.textContent = t('dash.ultimo_upload', {
            tipo: TIPOS_UPLOAD_DASH[importacao.tipo] ? t(TIPOS_UPLOAD_DASH[importacao.tipo]) : importacao.tipo,
            qtd: tQuantidade(transacoes.length, 'comum.transacao', 'comum.transacoes'),
            quando: tempoRelativo(importacao.criadaEm)
        });
        linha.title = importacao.nomeArquivo;
        linha.href = 'transactions.html?upload=ultimo';
        linha.hidden = false;
    } catch (erro) {
        console.error('Erro ao carregar o último upload:', erro);
    }
}

function tempoRelativo(dataIso) {
    const formato = new Intl.RelativeTimeFormat(LOCALE_TEXTO, { numeric: 'auto' });
    const inicioDoDia = d => new Date(d.getFullYear(), d.getMonth(), d.getDate());
    const dias = Math.round((inicioDoDia(new Date(dataIso)) - inicioDoDia(new Date())) / 86400000);
    if (dias > -30) return formato.format(dias, 'day');
    if (dias > -365) return formato.format(Math.round(dias / 30), 'month');
    return formato.format(Math.round(dias / 365), 'year');
}
