const API_URL = '/api/categorias';

const container = document.getElementById('categories-container');
const categoryForm = document.getElementById('cat-form');
const editModal = document.getElementById('editModal');
const editForm = document.getElementById('edit-form');
const deleteModal = document.getElementById('deleteModal');

let selectedHex = '#10b981';
let editHex = null;
let idParaDeletar = null;
let categoriasAtuais = [];
let idEmEdicao = null;

document.addEventListener('DOMContentLoaded', () => {
    carregarCategorias();
    configurarColorPicker('create-color-grid', (color) => selectedHex = color);
    configurarColorPicker('edit-color-grid', (color) => editHex = color);

    configurarInputNumerico('limite-alerta');
    configurarInputNumerico('edit-limite');

    document.getElementById('confirmDeleteBtn').addEventListener('click', confirmarExclusao);
    document.getElementById('btn-cancelar-edicao').addEventListener('click', closeModal);
    document.getElementById('btn-cancelar-exclusao').addEventListener('click', closeDeleteModal);
    document.getElementById('busca-categoria').addEventListener('input', filtrarCategorias);
});

function normalizarBusca(texto) {
    return texto.normalize('NFD').replace(/\p{M}/gu, '').toLowerCase().trim();
}

function filtrarCategorias() {
    const termo = normalizarBusca(document.getElementById('busca-categoria').value);
    let algum = false;
    container.querySelectorAll('.category-card-item').forEach(card => {
        const aparece = !termo || normalizarBusca(card.dataset.nome).includes(termo);
        card.hidden = !aparece;
        if (aparece) algum = true;
    });
    let aviso = container.querySelector('.busca-sem-resultado');
    if (!aviso) {
        aviso = document.createElement('p');
        aviso.className = 'estado-vazio busca-sem-resultado';
        container.appendChild(aviso);
    }
    aviso.textContent = t('cat.nenhuma_encontrada');
    aviso.hidden = algum || container.querySelectorAll('.category-card-item').length === 0;
}

function configurarColorPicker(gridId, callback) {
    const grid = document.getElementById(gridId);

    const personalizada = document.createElement('button');
    personalizada.type = 'button';
    personalizada.className = 'color-dot color-custom';
    personalizada.title = t('cat.cor_personalizada');
    personalizada.setAttribute('aria-label', t('cat.cor_personalizada'));
    personalizada.innerHTML = '<input type="hidden" value="#ffffff">';
    grid.appendChild(personalizada);
    const seletor = personalizada.querySelector('input');
    personalizada.addEventListener('click', () => {
        const marcada = grid.querySelector('.color-dot.active[data-color]');
        const inicial = marcada ? marcada.getAttribute('data-color') : seletor.dataset.valida;
        abrirSeletorDeCor(inicial, personalizada, cor => {
            seletor.value = cor;
            seletor.dispatchEvent(new Event('change'));
        });
    });
    const ehEdicao = gridId === 'edit-color-grid';
    seletor.dataset.valida = seletor.value;

    const marcar = dot => {
        grid.querySelectorAll('.color-dot').forEach(d => d.classList.toggle('active', d === dot));
    };

    grid.querySelectorAll('.color-dot[data-color]').forEach(dot => {
        dot.addEventListener('click', () => {
            if (dot.classList.contains('em-uso')) {
                if (!ehEdicao) mostrarErro(dot.title);
                return;
            }
            marcar(dot);
            callback(dot.getAttribute('data-color'));
        });
    });

    seletor.addEventListener('change', () => {
        const cor = seletor.value.toLowerCase();
        if (!grid.offsetParent) {
            seletor.value = seletor.dataset.valida;
            return;
        }
        const dona = donaDaCor(cor, ehEdicao ? idEmEdicao : null);
        if (dona) {
            seletor.value = seletor.dataset.valida;
            if (!ehEdicao) mostrarErro(t('cat.cor_repetida', { nome: dona.nomeCategoria }));
            return;
        }
        seletor.dataset.valida = cor;
        const daPaleta = grid.querySelector(`.color-dot[data-color="${cor}"]`);
        if (daPaleta) {
            marcar(daPaleta);
        } else {
            personalizada.style.setProperty('--cor-escolhida', cor);
            personalizada.classList.add('com-cor');
            marcar(personalizada);
        }
        callback(cor);
    });
}

let seletorDeCor = null;

function hexParaHsv(hex) {
    const n = parseInt(hex.slice(1), 16);
    const r = (n >> 16 & 255) / 255, g = (n >> 8 & 255) / 255, b = (n & 255) / 255;
    const max = Math.max(r, g, b), min = Math.min(r, g, b), d = max - min;
    let h = 0;
    if (d) {
        if (max === r) h = ((g - b) / d) % 6;
        else if (max === g) h = (b - r) / d + 2;
        else h = (r - g) / d + 4;
        h *= 60;
        if (h < 0) h += 360;
    }
    return { h, s: max ? d / max : 0, v: max };
}

function hsvParaHex({ h, s, v }) {
    const canal = n => {
        const k = (n + h / 60) % 6;
        return v - v * s * Math.max(0, Math.min(k, 4 - k, 1));
    };
    return '#' + [canal(5), canal(3), canal(1)].map(x => Math.round(x * 255).toString(16).padStart(2, '0')).join('');
}

function criarSeletorDeCor() {
    const fundo = document.createElement('div');
    fundo.className = 'seletor-cor-fundo';
    fundo.hidden = true;
    fundo.innerHTML = `
        <div class="seletor-cor" role="dialog" aria-modal="true" aria-labelledby="seletor-cor-titulo">
            <h3 id="seletor-cor-titulo" class="seletor-cor-titulo"></h3>
            <div class="seletor-cor-area" tabindex="0" role="slider">
                <span class="seletor-cor-alca"></span>
            </div>
            <input type="range" class="seletor-cor-matiz" min="0" max="359" step="1">
            <div class="seletor-cor-linha">
                <span class="seletor-cor-previa"></span>
                <input type="text" class="seletor-cor-hex" maxlength="7" spellcheck="false" autocomplete="off">
            </div>
            <div class="seletor-cor-acoes">
                <button type="button" class="btn-cancel seletor-cor-cancelar"></button>
                <button type="button" class="seletor-cor-usar"></button>
            </div>
        </div>`;
    document.body.appendChild(fundo);

    const area = fundo.querySelector('.seletor-cor-area');
    const alca = fundo.querySelector('.seletor-cor-alca');
    const matiz = fundo.querySelector('.seletor-cor-matiz');
    const previa = fundo.querySelector('.seletor-cor-previa');
    const campoHex = fundo.querySelector('.seletor-cor-hex');
    const estado = { hsv: { h: 0, s: 0, v: 1 }, aoEscolher: null, origem: null };

    function desenhar() {
        const { h, s, v } = estado.hsv;
        const hex = hsvParaHex(estado.hsv);
        area.style.setProperty('--matiz', `hsl(${Math.round(h)}, 100%, 50%)`);
        alca.style.left = `${s * 100}%`;
        alca.style.top = `${(1 - v) * 100}%`;
        alca.style.background = hex;
        area.setAttribute('aria-valuetext', hex);
        matiz.value = Math.round(h);
        previa.style.background = hex;
        if (document.activeElement !== campoHex) campoHex.value = hex;
    }

    function pelaPosicao(evento) {
        const r = area.getBoundingClientRect();
        const x = Math.min(Math.max(evento.clientX - r.left, 0), r.width);
        const y = Math.min(Math.max(evento.clientY - r.top, 0), r.height);
        estado.hsv.s = r.width ? x / r.width : 0;
        estado.hsv.v = r.height ? 1 - y / r.height : 0;
        desenhar();
    }
    let arrastando = false;
    area.addEventListener('pointerdown', evento => {
        arrastando = true;
        try { area.setPointerCapture(evento.pointerId); } catch (e) { /* arrasto segue sem capture */ }
        area.focus({ preventScroll: true });
        pelaPosicao(evento);
    });
    area.addEventListener('pointermove', evento => { if (arrastando) pelaPosicao(evento); });
    const soltar = () => { arrastando = false; };
    area.addEventListener('pointerup', soltar);
    area.addEventListener('pointercancel', soltar);
    area.addEventListener('keydown', evento => {
        const passo = 0.02;
        const mudar = { ArrowLeft: ['s', -passo], ArrowRight: ['s', passo], ArrowUp: ['v', passo], ArrowDown: ['v', -passo] }[evento.key];
        if (!mudar) return;
        evento.preventDefault();
        estado.hsv[mudar[0]] = Math.min(Math.max(estado.hsv[mudar[0]] + mudar[1], 0), 1);
        desenhar();
    });

    matiz.addEventListener('input', () => {
        estado.hsv.h = Number(matiz.value);
        desenhar();
    });

    campoHex.addEventListener('input', () => {
        const texto = campoHex.value.trim();
        if (!/^#?[0-9a-f]{6}$/i.test(texto)) return;
        const novo = hexParaHsv('#' + texto.replace('#', '').toLowerCase());
        if (novo.s === 0) novo.h = estado.hsv.h;
        estado.hsv = novo;
        desenhar();
    });
    campoHex.addEventListener('blur', desenhar);

    function fechar() {
        fundo.hidden = true;
        estado.origem?.focus({ preventScroll: true });
    }

    fundo.querySelector('.seletor-cor-cancelar').addEventListener('click', fechar);
    fundo.querySelector('.seletor-cor-usar').addEventListener('click', () => {
        const cor = hsvParaHex(estado.hsv);
        const aoEscolher = estado.aoEscolher;
        fechar();
        aoEscolher(cor);
    });
    fundo.addEventListener('click', evento => { if (evento.target === fundo) fechar(); });
    fundo.addEventListener('keydown', evento => {
        if (evento.key === 'Escape') { evento.stopPropagation(); fechar(); }
    });

    return {
        abrir(corInicial, origem, aoEscolher) {
            fundo.querySelector('.seletor-cor-titulo').textContent = t('cat.cor_titulo');
            fundo.querySelector('.seletor-cor-cancelar').textContent = t('comum.cancelar');
            fundo.querySelector('.seletor-cor-usar').textContent = t('cat.cor_usar');
            area.setAttribute('aria-label', t('cat.cor_area'));
            matiz.setAttribute('aria-label', t('cat.cor_matiz'));
            campoHex.setAttribute('aria-label', t('cat.cor_codigo'));

            estado.hsv = hexParaHsv(/^#[0-9a-f]{6}$/i.test(corInicial || '') ? corInicial.toLowerCase() : '#10b981');
            estado.aoEscolher = aoEscolher;
            estado.origem = origem;
            fundo.hidden = false;
            desenhar();
            area.focus({ preventScroll: true });
        }
    };
}

function abrirSeletorDeCor(corInicial, origem, aoEscolher) {
    if (!seletorDeCor) seletorDeCor = criarSeletorDeCor();
    seletorDeCor.abrir(corInicial, origem, aoEscolher);
}

function donaDaCor(cor, idIgnorado) {
    if (!cor) return undefined;
    return categoriasAtuais.find(c => c.id !== idIgnorado && (c.corHex || '').toLowerCase() === cor.toLowerCase());
}

function atualizarPaleta(gridId, corEscolhida, idIgnorado) {
    const grid = document.getElementById(gridId);
    grid.querySelectorAll('.color-dot[data-color]').forEach(dot => {
        const dona = donaDaCor(dot.getAttribute('data-color'), idIgnorado);
        dot.classList.toggle('em-uso', Boolean(dona));
        dot.title = dona ? t('cat.cor_em_uso', { nome: dona.nomeCategoria }) : '';
        dot.classList.toggle('active', dot.getAttribute('data-color') === (corEscolhida || '').toLowerCase());
    });
    const personalizada = grid.querySelector('.color-custom');
    const daPaleta = grid.querySelector(`.color-dot[data-color="${(corEscolhida || '').toLowerCase()}"]`);
    const ehPersonalizada = Boolean(corEscolhida) && !daPaleta;
    personalizada.classList.toggle('active', ehPersonalizada);
    personalizada.classList.toggle('com-cor', ehPersonalizada);
    personalizada.style.setProperty('--cor-escolhida', ehPersonalizada ? corEscolhida : '');
    const seletor = personalizada.querySelector('input');
    if (ehPersonalizada) seletor.value = corEscolhida.toLowerCase();
    seletor.dataset.valida = seletor.value;
}

function escolherCorLivreParaCriar() {
    if (donaDaCor(selectedHex, null)) {
        const livre = [...document.querySelectorAll('#create-color-grid .color-dot[data-color]')]
            .map(dot => dot.getAttribute('data-color'))
            .find(cor => !donaDaCor(cor, null));
        if (livre) selectedHex = livre;
    }
    atualizarPaleta('create-color-grid', selectedHex, null);
}

function formatarLimite(texto) {
    const virgula = texto.indexOf(',');
    const inteiro = (virgula >= 0 ? texto.slice(0, virgula) : texto).replace(/\D/g, '').replace(/^0+(?=\d)/, '');
    const centavos = virgula >= 0 ? texto.slice(virgula + 1).replace(/\D/g, '').slice(0, 2) : null;
    const comPontos = inteiro.replace(/\B(?=(\d{3})+(?!\d))/g, '.');
    if (centavos === null) return comPontos;
    return (comPontos || '0') + ',' + centavos;
}

function limiteParaCampo(valor) {
    const numero = Number(valor) || 0;
    return formatarLimite(numero.toFixed(2).replace('.', ','));
}

function configurarInputNumerico(inputId) {
    const input = document.getElementById(inputId);
    input.addEventListener('input', (e) => {
        let texto = input.value;
        let cursor = input.selectionStart ?? texto.length;

        const colado = e.inputType === 'insertFromPaste' && e.dataTransfer ? e.dataTransfer.getData('text') : null;
        if (colado !== null && texto.replace(/\s/g, '') === colado.replace(/\s/g, '')) {
            const valor = lerValorBR(colado.replace(/[^0-9.,]/g, ''), 'pt');
            texto = isNaN(valor) ? texto : valor.toFixed(2).replace('.', ',').replace(/,00$/, '');
            cursor = texto.length;
        } else if (e.data === '.' || e.data === ',') {
            const antes = texto.slice(0, cursor - 1);
            const depois = texto.slice(cursor);
            const jaTemVirgula = (antes + depois).includes(',');
            texto = antes + (jaTemVirgula ? '' : ',') + depois;
            cursor = jaTemVirgula ? cursor - 1 : cursor;
        }

        let significativosAntes = texto.slice(0, cursor).replace(/[^0-9,]/g, '').length;
        const formatado = formatarLimite(texto);

        if (formatado.startsWith('0,') && !texto.split(',')[0].replace(/\D/g, '')) significativosAntes++;
        input.value = formatado;

        let posicao = 0, contados = 0;
        while (posicao < formatado.length && contados < significativosAntes) {
            if (/[0-9,]/.test(formatado[posicao])) contados++;
            posicao++;
        }
        input.setSelectionRange(posicao, posicao);
    });
}

async function carregarCategorias() {
    try {
        const response = await apiFetch(API_URL);
        if (!response.ok) throw new Error(`Status ${response.status}`);
        const categorias = await response.json();
        categoriasAtuais = categorias;
        escolherCorLivreParaCriar();
        renderizarGrid(categorias);
    } catch (error) {
        console.error('Erro ao carregar categorias:', error);
        container.innerHTML = `<p class="estado-vazio">${t('cat.erro_carregar')}</p>`;
    }
}

function renderizarGrid(categorias) {
    container.innerHTML = '';

    categorias.forEach(cat => {
        const card = document.createElement('div');
        card.className = 'category-card-item';
        card.dataset.nome = cat.nomeCategoria;

        card.innerHTML = `
            <div class="category-avatar" style="background-color: ${corSegura(cat.corHex)}"></div>
            <div class="category-details">
                <h3>${escaparHtml(cat.nomeCategoria)}</h3>
                <p>${t('cat.alerta', { valor: new Intl.NumberFormat(LOCALE_FORMATO, { style: 'currency', currency: 'BRL' }).format(Number(cat.limiteAlerta || 0)) })}</p>
            </div>
            <div class="category-actions">
                <button type="button" class="btn-icone btn-icone-editar edit-btn" title="${escaparHtml(t('cat.editar'))}" aria-label="${escaparHtml(t('cat.editar'))}">${ICONE_LAPIS}</button>
                <button type="button" class="btn-icone btn-icone-apagar delete-btn" title="${escaparHtml(t('cat.apagar'))}" aria-label="${escaparHtml(t('cat.apagar'))}">${ICONE_LIXEIRA}</button>
            </div>
        `;

        card.querySelector('.edit-btn').addEventListener('click', () => abrirModal(cat));
        card.querySelector('.delete-btn').addEventListener('click', () => abrirModalExclusao(cat.id));

        container.appendChild(card);
    });
    filtrarCategorias();
}

function lerLimite(inputId) {
    const texto = document.getElementById(inputId).value.trim();
    if (!texto) return 0;
    const valor = lerValorBR(texto, 'pt');
    if (isNaN(valor)) {
        mostrarErro(t('comum.valor_invalido'));
        return null;
    }
    return valor;
}

categoryForm.addEventListener('submit', (e) => {
    e.preventDefault();
    const limiteAlerta = lerLimite('limite-alerta');
    if (limiteAlerta === null) return;
    const dona = donaDaCor(selectedHex, null);
    if (dona) {
        mostrarErro(t('cat.cor_repetida', { nome: dona.nomeCategoria }));
        return;
    }
    const data = {
        nomeCategoria: document.getElementById('category-name').value.trim(),
        limiteAlerta,
        corHex: selectedHex
    };

    comBotaoOcupado(categoryForm.querySelector('button[type="submit"]'), async () => {
        const response = await apiFetch(API_URL, {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify(data)
        });

        if (!response.ok) {
            mostrarErro(await response.text(), t('cat.erro_criar'));
            return;
        }

        categoryForm.reset();
        carregarCategorias();
    });
});

function abrirModal(cat) {
    document.getElementById('edit-id').value = cat.id;
    document.getElementById('edit-name').value = cat.nomeCategoria;
    document.getElementById('edit-limite').value = limiteParaCampo(cat.limiteAlerta);

    editHex = cat.corHex || null;
    idEmEdicao = cat.id;
    atualizarPaleta('edit-color-grid', editHex, cat.id);

    editModal.style.display = 'flex';
}

function closeModal() {
    editModal.style.display = 'none';
}

editForm.addEventListener('submit', (e) => {
    e.preventDefault();
    const id = document.getElementById('edit-id').value;
    const limiteAlerta = lerLimite('edit-limite');
    if (limiteAlerta === null) return;
    const original = categoriasAtuais.find(c => String(c.id) === String(id));
    const dona = (original?.corHex || '').toLowerCase() !== (editHex || '').toLowerCase() ? donaDaCor(editHex, original?.id) : null;
    if (dona) {
        mostrarErro(t('cat.cor_repetida', { nome: dona.nomeCategoria }));
        return;
    }
    const data = {
        nomeCategoria: document.getElementById('edit-name').value.trim(),
        limiteAlerta,
        corHex: editHex
    };

    comBotaoOcupado(editForm.querySelector('button[type="submit"]'), async () => {
        const response = await apiFetch(`${API_URL}/${id}`, {
            method: 'PUT',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify(data)
        });

        if (response.ok) {
            closeModal();
            carregarCategorias();
        } else {
            mostrarErro(await response.text(), t('cat.erro_atualizar'));
        }
    });
});

function abrirModalExclusao(id) {
    idParaDeletar = id;
    deleteModal.style.display = 'flex';
}

function closeDeleteModal() {
    idParaDeletar = null;
    deleteModal.style.display = 'none';
}

async function confirmarExclusao(evento) {
    if (!idParaDeletar) return;
    const id = idParaDeletar;

    await comBotaoOcupado(evento && evento.currentTarget, async () => {
        const response = await apiFetch(`${API_URL}/${id}`, { method: 'DELETE' });

        if (response.ok) {
            closeDeleteModal();
            carregarCategorias();
        } else {
            mostrarErro(t('cat.erro_excluir'));
        }
    });
}
