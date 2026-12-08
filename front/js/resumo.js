const COR_SEM_CATEGORIA = '#475569';

async function carregarDadosFinanceiros() {
    const [respTransacoes, respCategorias, respUsuario] = await Promise.all([
        apiFetch('/api/transacoes'),
        apiFetch('/api/categorias'),
        apiFetch('/api/usuarios/me')
    ]);
    if (!respTransacoes.ok || !respCategorias.ok || !respUsuario.ok) {
        throw new Error('Falha ao carregar dados da API');
    }
    return {
        transacoes: await respTransacoes.json(),
        categorias: await respCategorias.json(),
        usuario: await respUsuario.json()
    };
}

function apenasConfirmadas(transacoes) {
    return transacoes.filter(t => t.status !== 'PENDENTE');
}

function mesDe(data) {
    return data.slice(0, 7);
}

function doMes(transacoes, mes) {
    return transacoes.filter(t => mesDe(t.dataGasto) === mes);
}

function saidas(transacoes) {
    return transacoes.filter(t => t.tipoTransacao === 'SAIDA' || ehEstornoDeCartao(t));
}

function entradas(transacoes) {
    return transacoes.filter(t => t.tipoTransacao === 'ENTRADA' && !ehEstornoDeCartao(t));
}

function somar(transacoes) {
    return transacoes.reduce((total, t) => total + valorDoGasto(t), 0);
}

function apenasGastos(transacoes) {
    return transacoes.filter(t => t.tipoTransacao === 'SAIDA');
}

function mesesDoAno(ano) {
    const hoje = new Date();
    const ultimo = Number(ano) === hoje.getFullYear() ? hoje.getMonth() : 11;
    return Array.from({ length: ultimo + 1 }, (_, i) => `${ano}-${String(i + 1).padStart(2, '0')}`);
}

function mesesDoRelatorio(transacoesDoAno, ano) {
    const meses = mesesDoAno(ano);
    const ultimoComDados = transacoesDoAno.reduce((maior, t) => (mesDe(t.dataGasto) > maior ? mesDe(t.dataGasto) : maior), '');
    while (meses[meses.length - 1] < ultimoComDados) {
        const proximo = Number(meses[meses.length - 1].slice(5)) + 1;
        meses.push(`${ano}-${String(proximo).padStart(2, '0')}`);
    }
    return meses;
}

function resumoMesAMes(transacoes, meses) {
    return meses.map(mes => {
        const doMesAtual = doMes(transacoes, mes);
        return { mes, entrou: somar(entradas(doMesAtual)), saiu: somar(saidas(doMesAtual)) };
    });
}

function formatarSaldo(valor) {
    return (valor > 0 ? '+' : '') + formatarMoeda(valor);
}

function mesAtual() {
    const hoje = new Date();
    return `${hoje.getFullYear()}-${String(hoje.getMonth() + 1).padStart(2, '0')}`;
}

function anoInicialDasTransacoes(transacoes) {
    const anoAtual = new Date().getFullYear();
    return transacoes.reduce((menor, t) => Math.min(menor, Number(t.dataGasto.slice(0, 4)) || anoAtual), anoAtual);
}

function criarSeletorDeMes(container, transacoes, aoMudar, { permitirAno = false } = {}) {
    container.innerHTML = `
        <button type="button" class="seletor-botao" aria-haspopup="dialog" aria-expanded="false">
            <span class="calendario-texto"></span>
            <span class="calendario-icone" aria-hidden="true">📅</span>
        </button>`;
    const calendario = criarCalendario(container.querySelector('.seletor-botao'), aoMudar,
        { modo: 'mes', anoInicial: anoInicialDasTransacoes(transacoes), permitirAno });
    return calendario;
}

function nomeDoMes(mes) {
    const [ano, numero] = mes.split('-');
    return `${nomeMesIdioma(Number(numero) - 1)}, ${ano}`;
}

function diasNoMes(mes) {
    const [ano, numero] = mes.split('-').map(Number);
    return new Date(ano, numero, 0).getDate();
}

function calcularOrcamento(orcamentos, categorias, mes) {
    const vigente = orcamentos.filter(o => o.mes <= mes).pop();
    if (vigente && vigente.valor != null) {
        return { valor: Number(vigente.valor), origem: 'usuario' };
    }
    if (mes < mesAtual()) {
        return { valor: 0, origem: 'nenhum' };
    }
    const somaLimites = categorias.reduce((total, c) => total + Number(c.limiteAlerta || 0), 0);
    return { valor: somaLimites, origem: somaLimites > 0 ? 'categorias' : 'nenhum' };
}

function gastosPorCategoria(transacoes, categorias) {
    const grupos = new Map();
    saidas(transacoes).forEach(transacao => {
        const id = transacao.categoria ? transacao.categoria.id : null;
        if (!grupos.has(id)) {
            const categoria = categorias.find(c => c.id === id);
            grupos.set(id, {
                nome: categoria ? categoria.nomeCategoria : t('comum.sem_categoria'),
                cor: categoria ? corSegura(categoria.corHex) : COR_SEM_CATEGORIA,
                limite: categoria && categoria.limiteAlerta ? Number(categoria.limiteAlerta) : 0,
                total: 0
            });
        }
        grupos.get(id).total += valorDoGasto(transacao);
    });

    return [...grupos.values()].filter(g => g.total > 0.005).sort((a, b) => b.total - a.total);
}

function formatarMoeda(valor) {
    return new Intl.NumberFormat(LOCALE_FORMATO, { style: 'currency', currency: 'BRL' }).format(valor);
}

function formatarData(dataString) {
    const [ano, mes, dia] = dataString.split('-');
    return `${dia}/${mes}/${ano}`;
}
