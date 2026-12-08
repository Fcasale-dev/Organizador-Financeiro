import { test, describe, beforeEach } from 'node:test';
import assert from 'node:assert/strict';
import vm from 'node:vm';
import { ler } from './carregar-front.mjs';

// IndexedDB mínimo em memória: só o que o api.js usa (open, lojas, put/get/getAll/delete/clear).
function indexedDbFalso() {
    const lojas = new Map();
    const assincrono = fn => setTimeout(fn, 0);
    const db = {
        objectStoreNames: { contains: nome => lojas.has(nome) },
        createObjectStore(nome, { keyPath }) { lojas.set(nome, { keyPath, dados: new Map() }); },
        transaction(nome) {
            const loja = lojas.get(nome);
            const transacao = {};
            const pedido = resultado => { const p = { result: resultado }; assincrono(() => transacao.oncomplete?.()); return p; };
            transacao.objectStore = () => ({
                put: valor => { loja.dados.set(valor[loja.keyPath], structuredClone(valor)); return pedido(undefined); },
                get: chave => pedido(structuredClone(loja.dados.get(chave))),
                getAll: () => pedido([...loja.dados.values()].map(v => structuredClone(v))),
                delete: chave => { loja.dados.delete(chave); return pedido(undefined); },
                clear: () => { loja.dados.clear(); return pedido(undefined); }
            });
            return transacao;
        }
    };
    return {
        lojas,
        open() {
            const pedido = { result: db };
            assincrono(() => { pedido.onupgradeneeded?.(); pedido.onsuccess?.(); });
            return pedido;
        }
    };
}

function carregarApi({ usuarioId = 7 } = {}) {
    const idb = indexedDbFalso();
    const chamadas = [];
    let rede = async () => { throw new TypeError('sem rede'); };
    const ouvintes = {};
    const contexto = vm.createContext({
        indexedDB: idb,
        localStorage: { getItem: chave => (chave === 'usuario' ? JSON.stringify({ id: usuarioId }) : null), removeItem() {} },
        navigator: { onLine: true },
        window: { location: { port: '', protocol: 'https:', hostname: 'app', href: '' }, isSecureContext: false, addEventListener: (tipo, fn) => { ouvintes[tipo] = fn; } },
        document: { addEventListener() {}, documentElement: { classList: { add() {} } }, body: null, readyState: 'complete', getElementById: () => null },
        crypto: { randomUUID: (() => { let n = 0; return () => `00000000-0000-4000-8000-${String(++n).padStart(12, '0')}`; })() },
        // O prazo de espera da rede passa na hora, para o teste não esperar segundos de verdade.
        setTimeout: (fn, ms) => setTimeout(fn, ms >= 1000 ? 1 : ms),
        AbortController, DOMException, Response, clearTimeout, structuredClone, JSON, Date, Promise,
        IDIOMA: 'pt-BR',
        t: (chave, valores) => (valores ? `${chave} ${JSON.stringify(valores)}` : chave),
        fetch: (url, opcoes) => { chamadas.push({ url, opcoes }); return rede(url, opcoes); }
    });
    contexto.window.indexedDB = idb;
    vm.runInContext(ler('js/api.js'), contexto, { filename: 'api.js' });
    return {
        contexto, idb, chamadas,
        usarRede(fn) { rede = fn; },
        apiFetch: (...args) => contexto.apiFetch(...args),
        offlineDesde: () => vm.runInContext('offlineDesde', contexto),
        fila: () => vm.runInContext('filaOffline.doUsuario()', contexto)
    };
}

const json = (corpo, status = 200) => new Response(JSON.stringify(corpo), { status, headers: { 'Content-Type': 'application/json' } });

describe('modo offline (api.js)', () => {
    let api;
    beforeEach(() => { api = carregarApi(); });

    test('com rede, guarda a cópia; sem rede, a tela recebe a cópia e entra no modo offline', async () => {
        api.usarRede(async () => json([{ id: 1, descricao: 'Feira' }]));
        assert.deepEqual(await (await api.apiFetch('/api/transacoes')).json(), [{ id: 1, descricao: 'Feira' }]);
        assert.equal(api.offlineDesde(), null);

        api.usarRede(async () => { throw new TypeError('sem rede'); });
        const offline = await api.apiFetch('/api/transacoes');
        assert.deepEqual(await offline.json(), [{ id: 1, descricao: 'Feira' }]);
        assert.notEqual(api.offlineDesde(), null);
    });

    test('API fora do ar (502 do tailscale serve) também usa a cópia', async () => {
        api.usarRede(async () => json([{ id: 9, nomeCategoria: 'Mercado' }]));
        await api.apiFetch('/api/categorias');
        api.usarRede(async () => new Response('', { status: 502 }));
        assert.deepEqual(await (await api.apiFetch('/api/categorias')).json(), [{ id: 9, nomeCategoria: 'Mercado' }]);
    });

    test('só guarda o que as telas leem: POST, relatório e importações nunca vão para a cópia', async () => {
        api.usarRede(async () => json({ ok: true }));
        await api.apiFetch('/api/transacoes', { method: 'POST', body: '{}' });
        await api.apiFetch('/api/transacoes/relatorio-anual?ano=2026&formato=pdf');
        await api.apiFetch('/api/transacoes/importacoes?tipos=EXTRATO_PDF&limite=100');
        assert.equal(api.idb.lojas.get('respostas').dados.size, 0);
    });

    test('a cópia é por usuário: outro usuário no mesmo aparelho não vê a do primeiro', async () => {
        api.usarRede(async () => json([{ id: 1 }]));
        await api.apiFetch('/api/transacoes');
        assert.deepEqual([...api.idb.lojas.get('respostas').dados.keys()], ['7|/api/transacoes']);
    });

    test('sessão encerrada (401) apaga a cópia, mas não a fila de gastos ainda não enviados', async () => {
        api.usarRede(async () => json([{ id: 1 }]));
        await api.apiFetch('/api/transacoes');
        await vm.runInContext(`filaOffline.adicionar({ descricao: 'Lanche', amount: 10, dataGasto: '2026-12-08', tipoTransacao: 'SAIDA', tipoOrigem: 'DINHEIRO' })`, api.contexto);
        api.contexto.navigator.onLine = false;
        api.usarRede(async () => new Response('', { status: 401 }));
        await api.apiFetch('/api/categorias');
        assert.equal(api.idb.lojas.get('respostas').dados.size, 0);
        assert.equal((await api.fila()).length, 1);
    });

    test('gasto da fila aparece na lista marcado como aguardando envio, com a categoria escolhida', async () => {
        await vm.runInContext(`filaOffline.adicionar({ descricao: 'Lanche', amount: 18.5, dataGasto: '2026-12-08', tipoTransacao: 'SAIDA', tipoOrigem: 'DINHEIRO', categoria: { id: 3 } })`, api.contexto);
        api.contexto.navigator.onLine = false;
        api.usarRede(async () => json([{ id: 1, descricao: 'Feira' }]));
        const lista = await (await api.apiFetch('/api/transacoes')).json();
        assert.equal(lista.length, 2);
        const naFila = lista.find(t => t.pendenteEnvio);
        assert.equal(naFila.descricao, 'Lanche');
        assert.equal(naFila.categoria.id, 3);
        assert.equal(naFila.status, 'CONFIRMADA');
        assert.ok(naFila.id < 0, 'id negativo não colide com os do banco');
    });

    test('com rede, a fila é enviada antes da lista, com o código do aparelho, e sai da fila', async () => {
        await vm.runInContext(`filaOffline.adicionar({ descricao: 'Lanche', amount: 18.5, dataGasto: '2026-12-08', tipoTransacao: 'SAIDA', tipoOrigem: 'DINHEIRO' })`, api.contexto);
        api.usarRede(async (url, opcoes) => (opcoes.method === 'POST' ? json({ id: 50 }, 201) : json([{ id: 50, descricao: 'LANCHE' }])));
        const lista = await (await api.apiFetch('/api/transacoes')).json();
        const envio = api.chamadas.find(c => c.opcoes.method === 'POST');
        assert.match(envio.opcoes.headers['Idempotency-Key'], /^[0-9a-f-]{36}$/);
        assert.equal(api.chamadas.indexOf(envio), 0, 'envia antes de buscar a lista');
        assert.equal((await api.fila()).length, 0);
        assert.deepEqual(lista, [{ id: 50, descricao: 'LANCHE' }], 'sem duplicar o que acabou de ser gravado');
    });

    test('envio recusado (400) fica na fila marcado como não enviado; queda de rede tenta de novo depois', async () => {
        await vm.runInContext(`filaOffline.adicionar({ descricao: 'A', amount: 1, dataGasto: '2026-12-08', tipoTransacao: 'SAIDA', tipoOrigem: 'DINHEIRO' })`, api.contexto);
        api.usarRede(async (url, opcoes) => (opcoes.method === 'POST' ? new Response('Categoria inválida', { status: 400 }) : json([])));
        await api.apiFetch('/api/transacoes');
        const [recusado] = await api.fila();
        assert.equal(recusado.erro, 'Categoria inválida');

        await vm.runInContext(`filaOffline.adicionar({ descricao: 'B', amount: 2, dataGasto: '2026-12-08', tipoTransacao: 'SAIDA', tipoOrigem: 'DINHEIRO' })`, api.contexto);
        api.usarRede(async () => { throw new TypeError('caiu'); });
        await api.apiFetch('/api/transacoes').catch(() => {});
        const fila = await api.fila();
        assert.equal(fila.length, 2);
        assert.equal(fila.find(i => i.corpo.descricao === 'B').erro, null);
    });

    test('Tailscale ligado sem internet (pedido pendurado): desiste no prazo e usa a cópia', async () => {
        api.usarRede(async () => json([{ id: 1, descricao: 'Feira' }]));
        await api.apiFetch('/api/transacoes');
        api.usarRede((url, opcoes) => new Promise((ok, falha) => opcoes.signal.addEventListener('abort', () => falha(opcoes.signal.reason))));
        assert.deepEqual(await (await api.apiFetch('/api/transacoes')).json(), [{ id: 1, descricao: 'Feira' }]);
        assert.notEqual(api.offlineDesde(), null);
    });

    test('depois do primeiro pedido sem resposta, os outros da tela vão direto para a cópia', async () => {
        api.usarRede(async () => json([{ id: 1 }]));
        await api.apiFetch('/api/transacoes');
        await api.apiFetch('/api/categorias');
        api.usarRede(async () => { throw new TypeError('sem rede'); });
        await api.apiFetch('/api/transacoes');
        const antes = api.chamadas.length;
        assert.deepEqual(await (await api.apiFetch('/api/categorias')).json(), [{ id: 1 }]);
        assert.equal(api.chamadas.length, antes, 'não tentou a rede de novo');
    });

    test('aparelho sem conexão (modo avião sem VPN) usa a cópia sem tentar a rede', async () => {
        api.usarRede(async () => json([{ id: 2 }]));
        await api.apiFetch('/api/categorias');
        api.contexto.navigator.onLine = false;
        const antes = api.chamadas.length;
        assert.deepEqual(await (await api.apiFetch('/api/categorias')).json(), [{ id: 2 }]);
        assert.equal(api.chamadas.length, antes);
    });
});
