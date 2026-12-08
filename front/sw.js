// O publicar.sh troca 'dev' pelo commit + horário: versão nova = cache novo, e o app se atualiza sozinho.
const VERSAO = 'dev';
const CACHE = `organizador-${VERSAO}`;

// Só a tela. /api nunca passa por aqui: a cópia offline dos dados fica no IndexedDB (api.js).
const ARQUIVOS = [
    'analytics.html', 'categories.html', 'dashboard.html', 'esqueci-senha.html', 'login.html',
    'redefinir-senha.html', 'reports.html', 'scan-notes.html', 'transactions.html', 'upload.html',
    'manifest.json',
    'css/analytics.css', 'css/categories.css', 'css/login.css', 'css/reports.css', 'css/responsive.css',
    'css/scan-notes.css', 'css/style.css', 'css/transactions.css', 'css/upload.css',
    'js/analitycs.js', 'js/api.js', 'js/calendario.js', 'js/categories.js', 'js/dashboard.js',
    'js/esqueci-senha.js', 'js/global.js', 'js/i18n.js', 'js/login.js', 'js/menu-select.js', 'js/notes.js',
    'js/redefinir-senha.js', 'js/reports.js', 'js/resumo.js', 'js/transactions.js', 'js/upload.js',
    'icons/icone.svg', 'icons/icone-maskable.svg', 'icons/icone-192.png', 'icons/icone-512.png', 'icons/icone-maskable-512.png',
    'icons/apple-touch-icon.png'
];

self.addEventListener('install', evento => {
    // Sem Cache-Control no servidor, o navegador entregaria a cópia velha do próprio cache HTTP para a versão nova.
    const doServidor = ARQUIVOS.map(arquivo => new Request(arquivo, { cache: 'reload' }));
    evento.waitUntil(caches.open(CACHE).then(cache => cache.addAll(doServidor)).then(() => self.skipWaiting()));
});

self.addEventListener('activate', evento => {
    evento.waitUntil(caches.keys()
        .then(nomes => Promise.all(nomes.filter(n => n.startsWith('organizador-') && n !== CACHE).map(n => caches.delete(n))))
        .then(() => self.clients.claim()));
});

function deveCuidar(requisicao) {
    const url = new URL(requisicao.url);
    return requisicao.method === 'GET' && url.origin === self.location.origin && !url.pathname.startsWith('/api/');
}

async function doCacheOuRede(requisicao) {
    // ignoreSearch: redefinir-senha.html?token=... usa a mesma página guardada.
    const guardada = await caches.match(requisicao, { ignoreSearch: true });
    return guardada || fetch(requisicao);
}

async function daRedeOuCache(requisicao) {
    try {
        return await fetch(requisicao);
    } catch (erro) {
        const guardada = await caches.match(requisicao, { ignoreSearch: true });
        if (guardada) return guardada;
        throw erro;
    }
}

self.addEventListener('fetch', evento => {
    if (!deveCuidar(evento.request)) return;
    // No PC (versão 'dev') a rede vem primeiro, para mudanças no código aparecerem sem limpar o cache.
    evento.respondWith(VERSAO === 'dev' ? daRedeOuCache(evento.request) : doCacheOuRede(evento.request));
});
