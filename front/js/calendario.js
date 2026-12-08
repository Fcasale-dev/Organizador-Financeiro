function criarCalendario(botao, aoMudar, opcoes = {}) {
    const soMes = opcoes.modo === 'mes';
    const soAno = opcoes.modo === 'ano';
    const soDia = opcoes.modo === 'dia';
    const anoInicial = opcoes.anoInicial ?? -Infinity;

    const texto = botao.querySelector('.calendario-texto');
    const popover = document.createElement('div');
    popover.className = 'calendario-popover';
    popover.hidden = true;
    popover.setAttribute('role', 'dialog');
    botao.after(popover);

    const hoje = new Date();
    const anoAtual = hoje.getFullYear();
    const mesAtualIndice = hoje.getMonth();
    const doisDigitos = n => String(n).padStart(2, '0');
    const isoMes = (a, m) => `${a}-${doisDigitos(m + 1)}`;
    const hojeIso = `${isoMes(anoAtual, mesAtualIndice)}-${doisDigitos(hoje.getDate())}`;

    const ontem = new Date(anoAtual, mesAtualIndice, hoje.getDate() - 1);
    const ontemIso = `${isoMes(ontem.getFullYear(), ontem.getMonth())}-${doisDigitos(ontem.getDate())}`;

    let valor = soAno ? String(anoAtual) : soMes ? isoMes(anoAtual, mesAtualIndice) : soDia ? hojeIso : '';
    let tela = 'dias';
    let ano = anoAtual;
    let mes = mesAtualIndice;

    const mesBloqueado = (a, m) => soMes && (a < anoInicial || a > anoAtual || (a === anoAtual && m > mesAtualIndice));
    const anoBloqueado = a => (soMes || soAno) && (a < anoInicial || a > anoAtual);
    const anoSemDados = a => Boolean(opcoes.anosComDados) && a !== anoAtual && !opcoes.anosComDados().has(String(a));

    const diasSemana = Array.from({ length: 7 }, (_, i) =>
        new Intl.DateTimeFormat(LOCALE_TEXTO, { weekday: 'narrow' }).format(new Date(2023, 0, 1 + i)));

    function atualizarTexto() {
        if (!valor) {
            texto.textContent = t('tr.todas_datas');
        } else if (valor.length === 4) {
            texto.textContent = `${t('cal.ano')} ${valor}`;
        } else if (valor.length === 7) {
            const [a, m] = valor.split('-').map(Number);
            texto.textContent = `${nomeMesIdioma(m - 1)} ${a}`;
        } else {
            const [a, m, d] = valor.split('-').map(Number);
            const data = new Date(a, m - 1, d).toLocaleDateString(LOCALE_FORMATO);
            const nome = !soDia ? '' : valor === hojeIso ? t('cal.hoje') : valor === ontemIso ? t('cal.ontem') : '';
            texto.textContent = nome ? `${nome} · ${data}` : data;
        }
        if (!soMes && !soAno && !soDia) botao.classList.toggle('calendario-ativo', Boolean(valor));
    }

    function definir(novo) {
        valor = novo;
        atualizarTexto();
        aoMudar(valor);
    }

    function cabecalho(titulo, podeVoltar = true, podeAvancar = true) {
        return `
            <div class="cal-cabecalho">
                <button type="button" class="cal-seta" data-acao="anterior" aria-label="${t('cal.anterior')}"${podeVoltar ? '' : ' disabled'}>‹</button>
                <div class="cal-titulo">${titulo}</div>
                <button type="button" class="cal-seta" data-acao="proximo" aria-label="${t('cal.proximo')}"${podeAvancar ? '' : ' disabled'}>›</button>
            </div>`;
    }

    function desenharDias() {
        const primeiroDia = new Date(ano, mes, 1).getDay();
        const inicio = new Date(ano, mes, 1 - primeiroDia);
        let celulas = diasSemana.map(d => `<span class="cal-semana">${d}</span>`).join('');
        for (let i = 0; i < 42; i++) {
            const dia = new Date(inicio.getFullYear(), inicio.getMonth(), inicio.getDate() + i);
            const iso = `${isoMes(dia.getFullYear(), dia.getMonth())}-${doisDigitos(dia.getDate())}`;
            const classes = ['cal-celula', 'cal-dia'];
            if (dia.getMonth() !== mes) classes.push('cal-fora');
            if (dia.getDay() === 0 || dia.getDay() === 6) classes.push('cal-fim-semana');
            if (iso === hojeIso) classes.push('cal-hoje');
            if (iso === valor) classes.push('cal-selecionado');
            celulas += `<button type="button" class="${classes.join(' ')}" data-dia="${iso}">${dia.getDate()}</button>`;
        }
        const mesInteiro = valor === isoMes(ano, mes);
        return cabecalho(`
                <button type="button" class="cal-titulo-botao${mesInteiro ? ' cal-titulo-selecionado' : ''}" data-acao="meses">${nomeMesIdioma(mes)}</button>
                <button type="button" class="cal-titulo-botao${valor === String(ano) ? ' cal-titulo-selecionado' : ''}" data-acao="anos">${ano}</button>`)
            + `<div class="cal-grade cal-grade-dias">${celulas}</div>`;
    }

    function desenharMeses() {
        let celulas = '';
        for (let i = 0; i < 12; i++) {
            const classes = ['cal-celula', 'cal-bloco'];
            if (i === mesAtualIndice && ano === anoAtual) classes.push('cal-hoje');
            if (valor.length > 4 && valor.startsWith(isoMes(ano, i))) classes.push('cal-selecionado');
            const bloqueado = mesBloqueado(ano, i) ? ' disabled' : '';
            celulas += `<button type="button" class="${classes.join(' ')}" data-mes="${i}"${bloqueado}>${nomeMesIdioma(i, true)}</button>`;
        }
        return cabecalho(`<button type="button" class="cal-titulo-botao${valor === String(ano) ? ' cal-titulo-selecionado' : ''}" data-acao="anos">${ano}</button>`,
                !anoBloqueado(ano - 1), !anoBloqueado(ano + 1))
            + `<div class="cal-grade cal-grade-blocos">${celulas}</div>`;
    }

    function desenharAnos() {
        const primeiro = ano - (ano % 12);
        let celulas = '';
        for (let a = primeiro; a < primeiro + 12; a++) {
            const classes = ['cal-celula', 'cal-bloco'];
            if (a === anoAtual) classes.push('cal-hoje');
            if (valor.startsWith(String(a))) classes.push('cal-selecionado');
            const bloqueado = anoBloqueado(a) || anoSemDados(a) ? ' disabled' : '';
            celulas += `<button type="button" class="${classes.join(' ')}" data-ano="${a}"${bloqueado}>${a}</button>`;
        }
        return cabecalho(`<span class="cal-titulo-faixa">${primeiro} – ${primeiro + 11}</span>`,
                !anoBloqueado(primeiro - 1), !anoBloqueado(primeiro + 12))
            + `<div class="cal-grade cal-grade-blocos">${celulas}</div>`;
    }

    function desenhar() {
        const corpo = tela === 'dias' ? desenharDias() : tela === 'meses' ? desenharMeses() : desenharAnos();
        const limpar = soDia ? `<button type="button" class="cal-rodape-botao" data-acao="ontem">${t('cal.ontem')}</button>`
            : soMes || soAno ? '<span></span>'
            : `<button type="button" class="cal-rodape-botao" data-acao="limpar">${t('cal.limpar')}</button>`;
        const atalho = soDia
            ? `<button type="button" class="cal-rodape-botao" data-acao="hoje">${t('cal.hoje')}</button>`
            : soAno
            ? `<button type="button" class="cal-rodape-botao" data-acao="este-ano">${t('cal.este_ano')}</button>`
            : `<button type="button" class="cal-rodape-botao" data-acao="este-mes">${t('cal.este_mes')}</button>`;
        popover.innerHTML = corpo + `
            <div class="cal-rodape">
                ${limpar}
                ${atalho}
            </div>`;
    }

    function abrir() {
        tela = soMes ? 'meses' : 'dias';
        if (valor.length === 4) {
            ano = Number(valor);
            mes = ano === anoAtual ? mesAtualIndice : 0;
            tela = 'meses';
        } else if (valor) {
            [ano, mes] = valor.split('-').map(Number);
            mes -= 1;
        } else {
            ano = anoAtual;
            mes = mesAtualIndice;
        }
        if (soAno) tela = 'anos';
        desenhar();
        popover.hidden = false;
        posicionar();
        botao.setAttribute('aria-expanded', 'true');
    }

    function posicionar() {
        const margem = 8;
        popover.classList.remove('cal-para-cima', 'cal-flutuante');
        popover.style.top = '';
        const base = popover.offsetParent || document.body;
        const largura = popover.offsetWidth;
        const larguraTela = document.documentElement.clientWidth;
        const rBotao = botao.getBoundingClientRect();
        const maximo = larguraTela - largura - margem;
        const esquerda = Math.max(margem, Math.min(rBotao.left + rBotao.width / 2 - largura / 2, maximo));
        popover.style.left = `${esquerda - base.getBoundingClientRect().left}px`;
        popover.style.right = 'auto';

        const altura = popover.getBoundingClientRect().height;
        if (rBotao.bottom + 6 + altura <= window.innerHeight - margem) return;
        if (rBotao.top - 6 - altura >= margem) {
            popover.classList.add('cal-para-cima');
            return;
        }
        popover.classList.add('cal-flutuante');
        popover.style.left = `${Math.max(margem, (Math.min(window.innerWidth, larguraTela) - largura) / 2)}px`;
        popover.style.top = `${Math.max(margem, (window.innerHeight - popover.offsetHeight) / 2)}px`;
    }

    function fechar() {
        popover.hidden = true;
        botao.setAttribute('aria-expanded', 'false');
    }

    function andar(passo) {
        if (tela === 'dias') {
            mes += passo;
            if (mes < 0) { mes = 11; ano--; }
            if (mes > 11) { mes = 0; ano++; }
            if (!soMes && !soAno && !soDia && valor.length !== 10) definir(isoMes(ano, mes));
        } else if (tela === 'meses') {
            ano += passo;
        } else {
            ano += passo * 12;
        }
        desenhar();
    }

    botao.addEventListener('click', () => (popover.hidden ? abrir() : fechar()));

    popover.addEventListener('click', evento => {
        const alvo = evento.target.closest('button');
        if (!alvo || alvo.disabled) return;
        const acao = alvo.dataset.acao;

        if (acao === 'anterior') andar(-1);
        else if (acao === 'proximo') andar(1);
        else if (acao === 'meses') { tela = 'meses'; desenhar(); }
        else if (acao === 'anos') { tela = 'anos'; desenhar(); }
        else if (acao === 'limpar') { definir(''); fechar(); }
        else if (acao === 'este-mes') { definir(isoMes(anoAtual, mesAtualIndice)); fechar(); }
        else if (acao === 'este-ano') { definir(String(anoAtual)); fechar(); }
        else if (acao === 'hoje') { definir(hojeIso); fechar(); }
        else if (acao === 'ontem') { definir(ontemIso); fechar(); }
        else if (alvo.dataset.dia) { definir(alvo.dataset.dia); fechar(); }
        else if (alvo.dataset.mes) {
            mes = Number(alvo.dataset.mes);
            if (!soDia) definir(isoMes(ano, mes));
            if (soMes) {
                fechar();
            } else {
                tela = 'dias';
                desenhar();
            }
        }
        else if (alvo.dataset.ano) {
            ano = Number(alvo.dataset.ano);
            if (soAno) {
                definir(String(ano));
                fechar();
                return;
            }
            if (!soDia && (!soMes || opcoes.permitirAno)) definir(String(ano));
            tela = 'meses';
            desenhar();
        }
    });

    // composedPath: o clique redesenha o calendário e o alvo já não está mais dentro dele.
    document.addEventListener('click', evento => {
        const caminho = evento.composedPath();
        if (!popover.hidden && !caminho.includes(popover) && !caminho.includes(botao)) fechar();
    });
    window.addEventListener('resize', () => { if (!popover.hidden) posicionar(); });
    document.addEventListener('scroll', evento => {
        if (!popover.hidden && !popover.contains(evento.target)) posicionar();
    }, true);
    document.addEventListener('keydown', evento => {
        if (evento.key === 'Escape' && !popover.hidden) { fechar(); botao.focus(); }
    });

    const icone = botao.querySelector('.calendario-icone');
    if (icone) icone.innerHTML = `<span class="cal-icone-dia">${hoje.getDate()}</span>`;

    atualizarTexto();

    return { valor: () => valor, definir: novo => { definir(novo); fechar(); } };
}
