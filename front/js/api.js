// Cookie SameSite=Strict: front e API precisam estar no mesmo host e protocolo.
// No PC (Live Server, porta 5500) a API fica na 8080; na VM o Tailscale entrega tela e /api no mesmo endereço.
const API_BASE = window.location.port === '5500' ? `${window.location.protocol}//${window.location.hostname}:8080` : '';

if (window.location.protocol === 'file:') {
    document.addEventListener('DOMContentLoaded', () => {
        document.body.innerHTML = `
            <div style="max-width: 560px; margin: 80px auto; padding: 24px; font-family: sans-serif;
                        color: #f3f4f6; background: #12161a; border: 1px solid #ef4444; border-radius: 12px;">
                <h2 style="margin-bottom: 12px;">${t('comum.abrir_servidor_titulo')}</h2>
                <p style="line-height: 1.5;">${t('comum.abrir_servidor_texto')}</p>
            </div>`;
    });
}

// Service worker só existe em HTTPS ou localhost.
if ('serviceWorker' in navigator && window.isSecureContext) {
    // A tela abre do cache: quando a versão nova assume, recarrega uma vez para não ficar na antiga até a próxima visita.
    const jaTinhaVersao = Boolean(navigator.serviceWorker.controller);
    navigator.serviceWorker.addEventListener('controllerchange', () => {
        if (jaTinhaVersao) window.location.reload();
    });
    window.addEventListener('load', () => navigator.serviceWorker.register('sw.js').catch(() => {}));
}

// Cópia offline: só o que as telas leem, por usuário; some ao sair ou quando a sessão é encerrada em outro aparelho.
const ROTAS_OFFLINE = [
    /^\/api\/transacoes$/, /^\/api\/categorias$/,
    /^\/api\/usuarios\/me$/, /^\/api\/usuarios\/me\/orcamentos$/, /^\/api\/transacoes\/importacoes\/ultima$/
];
// Com o Tailscale ligado e sem internet o pedido fica pendurado em vez de falhar. Conta só até o servidor
// começar a responder, para lista grande em rede lenta não cair na cópia no meio do download.
const ESPERA_REDE_MS = 4000;

async function fetchComPrazo(url, opcoes) {
    const controle = new AbortController();
    const prazo = setTimeout(() => controle.abort(new DOMException('sem resposta', 'TimeoutError')), ESPERA_REDE_MS);
    try {
        return await fetch(url, { ...opcoes, signal: controle.signal });
    } finally {
        clearTimeout(prazo);
    }
}

// Um pedido já ficou sem resposta nesta tela: os outros vão direto para a cópia em vez de esperar de novo.
let semRede = false;

const bancoOffline = (() => {
    let banco = null;
    function abrir() {
        if (!('indexedDB' in window)) return Promise.reject(new Error('sem IndexedDB'));
        banco ??= new Promise((ok, falha) => {
            const pedido = indexedDB.open('organizador-offline', 2);
            pedido.onupgradeneeded = () => {
                const db = pedido.result;
                if (!db.objectStoreNames.contains('respostas')) db.createObjectStore('respostas', { keyPath: 'chave' });
                if (!db.objectStoreNames.contains('fila')) db.createObjectStore('fila', { keyPath: 'idCliente' });
            };
            pedido.onsuccess = () => ok(pedido.result);
            pedido.onerror = () => falha(pedido.error);
        });
        return banco;
    }
    return async function operar(loja, modo, acao) {
        const db = await abrir();
        return new Promise((ok, falha) => {
            const transacao = db.transaction(loja, modo);
            const pedido = acao(transacao.objectStore(loja));
            transacao.oncomplete = () => ok(pedido.result);
            transacao.onerror = () => falha(transacao.error);
        });
    };
})();

const copiaOffline = {
    guardar: (chave, corpo) => bancoOffline('respostas', 'readwrite', loja => loja.put({ chave, corpo, salvoEm: Date.now() })),
    ler: chave => bancoOffline('respostas', 'readonly', loja => loja.get(chave)),
    // A fila não é apagada aqui: gasto lançado offline e ainda não enviado não pode se perder ao sair.
    apagarTudo: () => bancoOffline('respostas', 'readwrite', loja => loja.clear())
};

function usuarioLogadoId() {
    return JSON.parse(localStorage.getItem('usuario') || 'null')?.id ?? null;
}

// Gastos lançados sem conexão: ficam no aparelho até o servidor confirmar que gravou.
const filaOffline = {
    async adicionar(corpo) {
        const item = { idCliente: crypto.randomUUID(), usuarioId: usuarioLogadoId(), corpo, criadoEm: Date.now(), erro: null };
        await bancoOffline('fila', 'readwrite', loja => loja.put(item));
        return comoTransacao(item);
    },
    async doUsuario() {
        const id = usuarioLogadoId();
        const todos = await bancoOffline('fila', 'readonly', loja => loja.getAll()).catch(() => []);
        return todos.filter(item => item.usuarioId === id).sort((a, b) => a.criadoEm - b.criadoEm);
    },
    remover: idCliente => bancoOffline('fila', 'readwrite', loja => loja.delete(idCliente)),
    marcarErro: (item, erro) => bancoOffline('fila', 'readwrite', loja => loja.put({ ...item, erro }))
};

function comoTransacao(item) {
    return {
        ...item.corpo,
        id: -item.criadoEm,
        status: 'CONFIRMADA',
        manual: false,
        pendenteEnvio: true,
        idCliente: item.idCliente,
        erroEnvio: item.erro
    };
}

let sincronizando = null;

async function sincronizarFila() {
    sincronizando ??= (async () => {
        let enviados = 0;
        for (const item of await filaOffline.doUsuario()) {
            if (item.erro) continue;
            let resposta;
            try {
                resposta = await fetchComPrazo(`${API_BASE}/api/transacoes`, {
                    method: 'POST',
                    credentials: 'include',
                    headers: { 'Content-Type': 'application/json', 'X-Requested-With': 'XMLHttpRequest',
                        'Accept-Language': IDIOMA, 'Idempotency-Key': item.idCliente },
                    body: JSON.stringify(item.corpo)
                });
            } catch (erro) {
                break;
            }
            if (resposta.ok) {
                await filaOffline.remover(item.idCliente);
                enviados++;
            } else if (resposta.status === 400) {
                await filaOffline.marcarErro(item, await resposta.text());
            } else {
                // 401 (entrar de novo), 5xx: tenta na próxima vez, sem perder nada.
                break;
            }
        }
        if (enviados > 0) {
            const avisar = () => { if (typeof mostrarAviso === 'function') mostrarAviso(t('offline.enviados', { n: enviados }), 'sucesso'); };
            if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', avisar); else avisar();
        }
    })().finally(() => { sincronizando = null; });
    return sincronizando;
}

const ROTAS_COM_FILA = [/^\/api\/transacoes$/];

async function comFila(caminho, resposta) {
    if (!ROTAS_COM_FILA.some(rota => rota.test(caminho)) || !resposta.ok) return resposta;
    const fila = await filaOffline.doUsuario();
    if (fila.length === 0) return resposta;
    const lista = await resposta.json();
    return new Response(JSON.stringify([...lista, ...fila.map(comoTransacao)]),
        { status: resposta.status, headers: { 'Content-Type': 'application/json' } });
}

function chaveOffline(caminho, metodo) {
    if (metodo !== 'GET' || !ROTAS_OFFLINE.some(rota => rota.test(caminho))) return null;
    const id = usuarioLogadoId();
    return id ? `${id}|${caminho}` : null;
}

let offlineDesde = null;

function formatarMomentoOffline(instante) {
    const data = new Date(instante);
    const hora = data.toLocaleTimeString('pt-BR', { hour: '2-digit', minute: '2-digit' });
    const hoje = new Date().toDateString() === data.toDateString();
    return hoje ? t('offline.hoje', { hora }) : `${data.toLocaleDateString('pt-BR', { day: '2-digit', month: '2-digit' })}, ${hora}`;
}

function entrarModoOffline(salvoEm) {
    // Várias cópias numa tela: a faixa mostra a mais antiga.
    if (offlineDesde !== null && offlineDesde <= salvoEm) return;
    offlineDesde = salvoEm;
    document.documentElement.classList.add('modo-offline');
    const mostrar = () => {
        let faixa = document.getElementById('faixa-offline');
        if (!faixa) {
            faixa = document.createElement('div');
            faixa.id = 'faixa-offline';
            faixa.setAttribute('role', 'status');
            document.body.prepend(faixa);
        }
        faixa.textContent = t('offline.faixa', { quando: formatarMomentoOffline(salvoEm) });
    };
    if (document.body) mostrar(); else document.addEventListener('DOMContentLoaded', mostrar);
}

// Voltou a conexão: recarrega para trocar a cópia pelos dados atuais. Espera um pouco e confere de novo,
// porque sinal oscilando dispara "online" falso e o recarregar cancelaria a troca de tela.
window.addEventListener('online', () => {
    if (offlineDesde === null) return;
    setTimeout(() => { if (navigator.onLine && document.visibilityState === 'visible') window.location.reload(); }, 1500);
});
document.addEventListener('visibilitychange', () => {
    if (offlineDesde !== null && navigator.onLine && document.visibilityState === 'visible') window.location.reload();
});

const SO_COM_INTERNET = [
    '#btn-exportar', '#btn-editar-orcamento', '#btn-ultimo-upload', '#btn-apagar-upload',
    '.btn-apagar-upload', '.btn-create', '.btn-icone', 'tbody .btn-revisar', 'tbody .select-custom-wrapper',
    '.file-upload-card', '.source-type-card', '.user-dropdown .dropdown-item:not(.logout-button)'
].join(', ');

['click', 'mousedown', 'drop'].forEach(tipo => document.addEventListener(tipo, (evento) => {
    if (offlineDesde === null || !evento.target.closest?.(SO_COM_INTERNET)) return;
    evento.preventDefault();
    evento.stopPropagation();
    if (tipo === 'click' && typeof mostrarAviso === 'function') mostrarAviso(t('offline.indisponivel'), 'erro');
}, true));

async function daCopiaOffline(chave) {
    const copia = chave ? await copiaOffline.ler(chave).catch(() => null) : null;
    if (!copia) return null;
    entrarModoOffline(copia.salvoEm);
    return new Response(copia.corpo, { status: 200, headers: { 'Content-Type': 'application/json' } });
}

async function apiFetch(caminho, opcoes = {}) {
    const resposta = await apiFetchSemFila(caminho, opcoes);
    return comFila(caminho, resposta);
}

async function apiFetchSemFila(caminho, opcoes = {}) {
    const chave = chaveOffline(caminho, (opcoes.method || 'GET').toUpperCase());
    // Antes de buscar a lista, manda o que foi lançado offline: ela já volta com eles gravados.
    if (chave && (semRede || !navigator.onLine)) {
        const copia = await daCopiaOffline(chave);
        if (copia) return copia;
    }
    if (chave && ROTAS_COM_FILA.some(rota => rota.test(caminho)) && navigator.onLine) await sincronizarFila();
    let resposta;
    try {
        const pedido = {
            ...opcoes,
            credentials: 'include',
            headers: { 'X-Requested-With': 'XMLHttpRequest', 'Accept-Language': IDIOMA, ...(opcoes.headers || {}) }
        };
        resposta = chave ? await fetchComPrazo(`${API_BASE}${caminho}`, pedido) : await fetch(`${API_BASE}${caminho}`, pedido);
    } catch (erro) {
        const copia = await daCopiaOffline(chave);
        if (copia) {
            semRede = true;
            return copia;
        }
        throw erro;
    }

    const rotaDeEntrada = ['/api/usuarios/login', '/api/usuarios/logout', '/api/usuarios/esqueci-senha', '/api/usuarios/redefinir-senha']
        .some(rota => caminho.startsWith(rota));
    if (resposta.status === 401 && !rotaDeEntrada) {
        localStorage.removeItem('usuario');
        await copiaOffline.apagarTudo().catch(() => {});
        window.location.href = 'login.html';
        return resposta;
    }
    // 502-504: a API reiniciando (publicação) ou a VM fora; o tailscale serve responde no lugar dela.
    if (chave && resposta.status >= 502 && resposta.status <= 504) {
        return (await daCopiaOffline(chave)) || resposta;
    }
    if (chave && resposta.ok) {
        const corpo = await resposta.text();
        copiaOffline.guardar(chave, corpo).catch(() => {});
        return new Response(corpo, { status: resposta.status, statusText: resposta.statusText, headers: resposta.headers });
    }
    return resposta;
}
