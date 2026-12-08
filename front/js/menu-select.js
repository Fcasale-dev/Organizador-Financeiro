let menuSelectAberto = null;

document.addEventListener('click', evento => {
    if (menuSelectAberto && !evento.composedPath().includes(menuSelectAberto.caixa)) menuSelectAberto.fechar();
});
document.addEventListener('keydown', evento => {
    if (evento.key === 'Escape' && menuSelectAberto) menuSelectAberto.fechar(true);
});

function digitandoNoMenuAberto() {
    return menuSelectAberto && document.activeElement?.classList.contains('menu-select-busca')
        && menuSelectAberto.caixa.contains(document.activeElement);
}

document.addEventListener('scroll', evento => {
    if (!menuSelectAberto || menuSelectAberto.caixa.contains(evento.target)) return;
    if (digitandoNoMenuAberto()) menuSelectAberto.posicionar(); else menuSelectAberto.fechar();
}, true);
// Em tela de toque a barra de endereço também dispara resize: só reposiciona, não fecha.
window.addEventListener('resize', () => {
    if (!menuSelectAberto) return;
    if (telaDeToque.matches || digitandoNoMenuAberto()) menuSelectAberto.posicionar(); else menuSelectAberto.fechar();
});

// No celular, sem foco automático na busca para não subir o teclado.
const telaDeToque = window.matchMedia('(pointer: coarse)');

const MAX_OPCOES_SEM_BUSCA = 8;

function semAcento(texto) {
    return texto.normalize('NFD').replace(/\p{M}/gu, '').toLowerCase();
}

// O <select> fica escondido como fonte do valor: o resto do código segue usando select.value e 'change'.
function criarMenuSelect(select, { seta = false, busca: sempreComBusca = false } = {}) {
    const caixa = document.createElement('span');
    caixa.className = 'menu-select';

    const botao = document.createElement('button');
    botao.type = 'button';
    botao.className = select.className + ' menu-select-botao' + (seta ? ' menu-select-com-seta' : '');
    botao.setAttribute('aria-haspopup', 'listbox');
    botao.setAttribute('aria-expanded', 'false');
    if (select.getAttribute('aria-label')) botao.setAttribute('aria-label', select.getAttribute('aria-label'));

    const lista = document.createElement('div');
    lista.className = 'menu-select-lista';
    lista.setAttribute('role', 'listbox');
    lista.hidden = true;

    const busca = document.createElement('input');
    busca.type = 'search';
    busca.className = 'menu-select-busca';
    busca.autocomplete = 'off';
    const itens = document.createElement('div');
    itens.className = 'menu-select-itens';
    const vazio = document.createElement('p');
    vazio.className = 'menu-select-vazio';
    vazio.hidden = true;
    lista.append(busca, itens, vazio);

    select.hidden = true;
    select.after(caixa);
    caixa.append(botao, lista);

    const htmlOpcao = o => {
        const cor = o.dataset.cor ? corSegura(o.dataset.cor) : null;
        const estilo = cor ? ` style="--cor-opcao: ${cor}"` : '';
        return `
        <button type="button" class="menu-select-opcao${o.value === select.value ? ' selecionada' : ''}${o.parentElement.tagName === 'OPTGROUP' ? ' no-grupo' : ''}${cor ? ' com-cor' : ''}"
                role="option" aria-selected="${o.value === select.value}" data-valor="${escaparHtml(o.value)}"${estilo}>${escaparHtml(o.text)}</button>`;
    };

    function atualizar() {
        const opcao = select.options[select.selectedIndex];
        botao.textContent = opcao ? opcao.text.trim() : '';

        itens.innerHTML = [...select.children].map(filho => filho.tagName === 'OPTGROUP'
            ? `<span class="menu-select-grupo">${escaparHtml(filho.label)}</span>` + [...filho.children].map(htmlOpcao).join('')
            : htmlOpcao(filho)).join('');

        botao.classList.toggle('menu-select-ativo', select.selectedIndex > 0);
        busca.hidden = !sempreComBusca && select.options.length <= MAX_OPCOES_SEM_BUSCA;
    }

    function filtrar() {
        const termo = semAcento(busca.value.trim());
        let algumaVisivel = false;
        let grupo = null;
        let grupoTemVisivel = false;
        const fecharGrupo = () => { if (grupo) grupo.hidden = !grupoTemVisivel; };
        for (const el of itens.children) {
            if (el.classList.contains('menu-select-grupo')) {
                fecharGrupo();
                grupo = el;
                grupoTemVisivel = false;
                continue;
            }
            const aparece = !termo || semAcento(el.textContent).includes(termo);
            el.hidden = !aparece;
            if (aparece) { algumaVisivel = true; grupoTemVisivel = true; }
        }
        fecharGrupo();
        vazio.hidden = algumaVisivel;
    }

    const opcoesVisiveis = () => [...itens.querySelectorAll('.menu-select-opcao:not([hidden])')];

    busca.addEventListener('input', () => { filtrar(); posicionar(); });
    busca.addEventListener('keydown', evento => {
        if (evento.key === 'ArrowDown') { evento.preventDefault(); opcoesVisiveis()[0]?.focus(); }
        if (evento.key === 'Enter') { evento.preventDefault(); opcoesVisiveis()[0]?.click(); }
    });

    function posicionar() {
        const margem = 8;
        const r = botao.getBoundingClientRect();
        const largura = lista.offsetWidth;
        const altura = lista.offsetHeight;
        const larguraTela = document.documentElement.clientWidth;
        const alturaTela = window.innerHeight;

        const esquerda = Math.max(margem, Math.min(r.left, larguraTela - largura - margem));
        const cabeEmbaixo = r.bottom + 6 + altura <= alturaTela - margem;
        const cabeEmCima = r.top - 6 - altura >= margem;
        const topo = cabeEmbaixo || !cabeEmCima ? r.bottom + 6 : r.top - 6 - altura;

        lista.style.left = `${esquerda}px`;
        lista.style.top = `${topo}px`;

        lista.style.maxHeight = cabeEmbaixo || cabeEmCima ? '' : `${alturaTela - topo - margem}px`;
    }

    function abrir() {
        if (menuSelectAberto) menuSelectAberto.fechar();
        atualizar();
        lista.style.minWidth = `${botao.offsetWidth}px`;
        lista.style.maxHeight = '';
        busca.placeholder = t('comum.buscar_opcao');
        busca.setAttribute('aria-label', t('comum.buscar_opcao'));
        vazio.textContent = t('comum.nada_encontrado');
        busca.value = '';
        filtrar();
        lista.hidden = false;
        posicionar();
        botao.setAttribute('aria-expanded', 'true');
        menuSelectAberto = { caixa, fechar, posicionar };
        const selecionada = itens.querySelector('.selecionada');
        if (!busca.hidden) {
            if (selecionada) lista.scrollTop = selecionada.offsetTop - lista.clientHeight / 2;
            if (!telaDeToque.matches) busca.focus({ preventScroll: true });
        } else if (!telaDeToque.matches) {
            (selecionada || itens.querySelector('.menu-select-opcao'))?.focus({ preventScroll: true });
        }
    }

    function fechar(focarBotao = false) {
        lista.hidden = true;
        botao.setAttribute('aria-expanded', 'false');
        if (menuSelectAberto && menuSelectAberto.caixa === caixa) menuSelectAberto = null;
        if (focarBotao) botao.focus({ preventScroll: true });
    }

    botao.addEventListener('click', () => (lista.hidden ? abrir() : fechar()));

    lista.addEventListener('click', evento => {
        const opcao = evento.target.closest('.menu-select-opcao');
        if (!opcao) return;
        const mudou = select.value !== opcao.dataset.valor;
        select.value = opcao.dataset.valor;
        atualizar();
        fechar(true);
        if (mudou) select.dispatchEvent(new Event('change', { bubbles: true }));
    });

    lista.addEventListener('keydown', evento => {
        if (evento.target === busca) return;
        const opcoes = opcoesVisiveis();
        const atual = opcoes.indexOf(document.activeElement);
        if (evento.key === 'ArrowDown') { evento.preventDefault(); opcoes[Math.min(atual + 1, opcoes.length - 1)]?.focus(); }
        if (evento.key === 'ArrowUp') {
            evento.preventDefault();
            if (atual <= 0 && !busca.hidden) busca.focus(); else opcoes[Math.max(atual - 1, 0)]?.focus();
        }
    });

    atualizar();
    return { atualizar, botao };
}
