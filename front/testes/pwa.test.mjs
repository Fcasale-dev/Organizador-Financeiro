import { describe, test } from 'node:test';
import assert from 'node:assert/strict';
import { readdirSync, existsSync } from 'node:fs';
import vm from 'node:vm';
import { ler } from './carregar-front.mjs';

const raiz = new URL('../', import.meta.url);
const ORIGEM = 'https://organizador.exemplo.ts.net';

// Roda o sw.js com um navegador falso: guarda os ouvintes e simula cache e rede.
function carregarSw({ versao = 'dev', rede = async () => 'rede', guardadas = {} } = {}) {
    const ouvintes = {};
    const cachesAbertos = {};
    let codigo = ler('sw.js');
    if (versao !== 'dev') codigo = codigo.replace("const VERSAO = 'dev';", `const VERSAO = '${versao}';`);
    const contexto = vm.createContext({
        URL,
        console,
        Request: class { constructor(url, opcoes = {}) { this.url = url; this.cache = opcoes.cache; } },
        fetch: rede,
        self: {
            location: { origin: ORIGEM },
            addEventListener: (tipo, f) => { ouvintes[tipo] = f; },
            skipWaiting: async () => {},
            clients: { claim: async () => {} }
        },
        caches: {
            open: async nome => ({ addAll: async lista => { cachesAbertos[nome] = [...lista]; } }),
            match: async (req) => guardadas[new URL(req.url).pathname] ?? undefined,
            keys: async () => ['organizador-velho', 'organizador-dev', 'outro-app'],
            delete: async nome => { cachesAbertos[`apagado:${nome}`] = true; return true; }
        }
    });
    vm.runInContext(codigo, contexto, { filename: 'sw.js' });
    return { ouvintes, cachesAbertos, arquivos: vm.runInContext('ARQUIVOS', contexto) };
}

async function pedir(sw, caminho, { metodo = 'GET', origem = ORIGEM } = {}) {
    let resposta = null;
    sw.ouvintes.fetch({
        request: { url: origem + caminho, method: metodo },
        respondWith: promessa => { resposta = promessa; }
    });
    return resposta === null ? 'não interceptou' : await resposta;
}

function arquivosDaTela() {
    const lista = [];
    for (const nome of readdirSync(raiz)) {
        if (nome.endsWith('.html') || nome === 'manifest.json') lista.push(nome);
    }
    for (const pasta of ['css', 'js', 'icons']) {
        for (const nome of readdirSync(new URL(`${pasta}/`, raiz))) lista.push(`${pasta}/${nome}`);
    }
    return lista.sort();
}

describe('lista de arquivos do app', () => {
    test('guarda exatamente os arquivos da tela (nenhum esquecido, nenhum inexistente)', () => {
        assert.deepEqual([...carregarSw().arquivos].sort(), arquivosDaTela());
    });
    test('a instalação guarda essa lista buscando no servidor, não no cache do navegador', async () => {
        const sw = carregarSw();
        await new Promise(fim => sw.ouvintes.install({ waitUntil: p => p.then(fim) }));
        const pedidos = sw.cachesAbertos['organizador-dev'];
        assert.deepEqual(pedidos.map(r => r.url), [...sw.arquivos]);
        assert.ok(pedidos.every(r => r.cache === 'reload'));
    });
    test('versão nova apaga só os caches velhos do próprio app', async () => {
        const sw = carregarSw({ versao: 'abc123' });
        await new Promise(fim => sw.ouvintes.activate({ waitUntil: p => p.then(fim) }));
        assert.equal(sw.cachesAbertos['apagado:organizador-velho'], true);
        assert.equal(sw.cachesAbertos['apagado:organizador-dev'], true);
        assert.equal(sw.cachesAbertos['apagado:outro-app'], undefined);
    });
});

describe('o que passa pelo cache', () => {
    test('dados da API nunca', async () => {
        const sw = carregarSw({ versao: 'abc123', guardadas: { '/api/transacoes': 'dado velho' } });
        for (const rota of ['/api/transacoes', '/api/usuarios/me', '/api/relatorios/anual?ano=2025']) {
            assert.equal(await pedir(sw, rota), 'não interceptou', rota);
        }
    });
    test('envio (POST) nunca', async () => {
        assert.equal(await pedir(carregarSw(), '/dashboard.html', { metodo: 'POST' }), 'não interceptou');
    });
    test('outro site nunca', async () => {
        assert.equal(await pedir(carregarSw(), '/script.js', { origem: 'https://outro.exemplo' }), 'não interceptou');
    });
    test('publicado: a tela vem do celular, sem esperar a rede', async () => {
        const sw = carregarSw({ versao: 'abc123', rede: async () => 'rede', guardadas: { '/dashboard.html': 'cache' } });
        assert.equal(await pedir(sw, '/dashboard.html'), 'cache');
        assert.equal(await pedir(sw, '/redefinir-senha.html?token=abc'), 'rede');
    });
    test('no PC (dev): rede primeiro, cache só sem conexão', async () => {
        const online = carregarSw({ rede: async () => 'rede', guardadas: { '/dashboard.html': 'cache' } });
        assert.equal(await pedir(online, '/dashboard.html'), 'rede');
        const offline = carregarSw({ rede: async () => { throw new TypeError('sem rede'); }, guardadas: { '/dashboard.html': 'cache' } });
        assert.equal(await pedir(offline, '/dashboard.html'), 'cache');
    });
});

describe('páginas e manifesto', () => {
    const paginas = readdirSync(raiz).filter(n => n.endsWith('.html'));
    test('toda página aponta para o manifesto e carrega o api.js (que registra o app)', () => {
        for (const pagina of paginas) {
            const html = ler(pagina);
            assert.match(html, /<link rel="manifest" href="manifest\.json">/, pagina);
            assert.match(html, /<script src="(\.\/)?js\/api\.js"><\/script>/, pagina);
        }
    });
    test('manifesto aponta para ícones e página inicial que existem', () => {
        const manifesto = JSON.parse(ler('manifest.json'));
        assert.equal(manifesto.display, 'standalone');
        assert.ok(existsSync(new URL(manifesto.start_url, raiz)));
        for (const icone of manifesto.icons) assert.ok(existsSync(new URL(icone.src, raiz)), icone.src);
        assert.ok(manifesto.icons.some(i => i.purpose === 'maskable'));
        assert.ok(manifesto.icons.some(i => i.sizes === '512x512'));
    });
    test('o sw.js tem a linha de versão que o deploy troca', () => {
        assert.match(ler('sw.js'), /^const VERSAO = 'dev';\r?$/m);
    });
});
