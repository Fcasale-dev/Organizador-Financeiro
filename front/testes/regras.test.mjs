import { describe, test } from 'node:test';
import assert from 'node:assert/strict';
import { carregarFront, simples } from './carregar-front.mjs';

const f = carregarFront('global.js', 'resumo.js');

describe('lerValorBR', () => {
    const casos = [
        ['1.234,56', 1234.56], ['R$ 1.234,56', 1234.56], ['  12,5 ', 12.5], ['1.234', 1234],
        ['12.5', 12.5], ['0,99', 0.99], ['1.000.000', 1000000], ['7', 7]
    ];
    for (const [texto, esperado] of casos) {
        test(`pt: "${texto}" → ${esperado}`, () => assert.equal(f.lerValorBR(texto), esperado));
    }
    for (const texto of ['', null, undefined, 'abc', '-5', '1,2,3', '1.2,3,4', '12a']) {
        test(`pt: ${JSON.stringify(texto)} é inválido`, () => assert.ok(Number.isNaN(f.lerValorBR(texto))));
    }
    test('en: vírgula é milhar e ponto é decimal', () => {
        assert.equal(f.lerValorBR('1,234.56', 'en'), 1234.56);
        assert.equal(f.lerValorBR('1234.56', 'en'), 1234.56);
        assert.equal(f.lerValorBR('1,234', 'en'), 1234);
    });
    test('en: vírgula fora do lugar de milhar é recusada', () => {
        assert.ok(Number.isNaN(f.lerValorBR('12,5', 'en')));
        assert.ok(Number.isNaN(f.lerValorBR('1,23,456', 'en')));
    });
});

describe('mascararValorBR', () => {
    function campoFalso() {
        const campo = {
            value: '', selectionStart: 0, ouvinte: null,
            addEventListener(_, ouvinte) { this.ouvinte = ouvinte; },
            setSelectionRange(inicio) { this.selectionStart = inicio; }
        };
        f.mascararValorBR(campo);
        return campo;
    }
    // Simula digitar caractere por caractere no fim do campo.
    function digitar(texto) {
        const campo = campoFalso();
        for (const tecla of texto) {
            campo.value += tecla;
            campo.selectionStart = campo.value.length;
            campo.ouvinte({ data: tecla });
        }
        return campo;
    }
    function colar(texto) {
        const campo = campoFalso();
        campo.value = texto;
        campo.selectionStart = texto.length;
        campo.ouvinte({ data: null });
        return campo;
    }

    test('põe ponto de milhar enquanto digita', () => assert.equal(digitar('1234567').value, '1.234.567'));
    test('vírgula e no máximo 2 decimais', () => assert.equal(digitar('1234,567').value, '1.234,56'));
    test('ponto digitado vira vírgula', () => assert.equal(digitar('12.5').value, '12,5'));
    test('começar pela vírgula vira 0,', () => assert.equal(digitar(',5').value, '0,5'));
    test('tira zeros à esquerda', () => assert.equal(digitar('0007').value, '7'));
    test('ignora letras e símbolos', () => assert.equal(digitar('R$ 1a2b3').value, '123'));
    test('colar valor com ponto decimal', () => assert.equal(colar('1234.56').value, '1.234,56'));
    test('colar valor já formatado não muda', () => assert.equal(colar('1.234,56').value, '1.234,56'));
    test('cursor fica no fim depois do ponto de milhar', () => {
        const campo = digitar('1234');
        assert.equal(campo.selectionStart, campo.value.length);
    });
    test('o que a máscara escreve, o lerValorBR entende', () => {
        for (const texto of ['1234567', '1234,5', '12.34', ',75', '0001000,1']) {
            const mascarado = digitar(texto).value;
            assert.ok(!Number.isNaN(f.lerValorBR(mascarado)), `${texto} → ${mascarado}`);
        }
    });
});

describe('ehPagamentoDeFaturaNaConta', () => {
    const conta = (descricao, extra = {}) =>
        ({ descricao, tipoTransacao: 'SAIDA', tipoOrigem: 'CONTA_BANCARIA', ...extra });

    for (const descricao of ['PAGAMENTO FATURA CARTAO', 'PAGTO CARTÃO DE CRÉDITO', 'pagamento cartao credito',
        'FATURA.', 'DEB AUT CARTAO  DE  CREDITO']) {
        test(`"${descricao}" é pagamento de fatura`, () => assert.equal(f.ehPagamentoDeFaturaNaConta(conta(descricao)), true));
    }
    for (const descricao of ['PAGTO FATURAMENTO LOJA', 'FATURAS ANTIGAS', 'CARTAO DEBITO', 'MERCADO', '', null]) {
        test(`${JSON.stringify(descricao)} não é`, () => assert.equal(f.ehPagamentoDeFaturaNaConta(conta(descricao)), false));
    }
    test('linha do próprio cartão não conta', () => {
        assert.equal(f.ehPagamentoDeFaturaNaConta(conta('FATURA', { tipoOrigem: 'CARTAO_CREDITO' })), false);
    });
    test('entrada não conta', () => {
        assert.equal(f.ehPagamentoDeFaturaNaConta(conta('FATURA', { tipoTransacao: 'ENTRADA' })), false);
    });
});

describe('estorno de cartão', () => {
    test('entrada no cartão desconta do gasto', () => {
        const estorno = { tipoOrigem: 'CARTAO_CREDITO', tipoTransacao: 'ENTRADA', amount: '30.00' };
        assert.equal(f.ehEstornoDeCartao(estorno), true);
        assert.equal(f.valorDoGasto(estorno), -30);
    });
    test('entrada fora do cartão é receita normal', () => {
        const pix = { tipoOrigem: 'PIX', tipoTransacao: 'ENTRADA', amount: '30.00' };
        assert.equal(f.ehEstornoDeCartao(pix), false);
        assert.equal(f.valorDoGasto(pix), 30);
    });
});

describe('escaparHtml e cores', () => {
    test('escapa os 5 caracteres perigosos', () => {
        assert.equal(f.escaparHtml(`<img src=x onerror="a('b')">&`),
            '&lt;img src=x onerror=&quot;a(&#39;b&#39;)&quot;&gt;&amp;');
    });
    test('nulo vira texto vazio', () => assert.equal(f.escaparHtml(null), ''));
    test('corSegura só aceita #RRGGBB', () => {
        assert.equal(f.corSegura('#22aa55'), '#22aa55');
        for (const cor of ['red', '#fff', '#12345g', 'url(javascript:x)', '#22aa55;background:red', null]) {
            assert.equal(f.corSegura(cor), '#888888', String(cor));
        }
    });
    test('texto escuro em fundo claro e branco em fundo escuro', () => {
        assert.equal(f.corTextoSobre('#ffffff'), '#0b0d0f');
        assert.equal(f.corTextoSobre('#ffee00'), '#0b0d0f');
        assert.equal(f.corTextoSobre('#000000'), '#ffffff');
        assert.equal(f.corTextoSobre('#1e3a8a'), '#ffffff');
    });
});

describe('datas', () => {
    test('formatarData', () => assert.equal(f.formatarData('2025-03-07'), '07/03/2025'));
    test('diasNoMes conta ano bissexto', () => {
        assert.equal(f.diasNoMes('2024-02'), 29);
        assert.equal(f.diasNoMes('2025-02'), 28);
        assert.equal(f.diasNoMes('2025-12'), 31);
    });
    test('textoPeriodo', () => {
        assert.equal(f.textoPeriodo('2025-01-05', '2025-01-05'), '05/01/2025');
        assert.equal(f.textoPeriodo('2025-01-05', null), '05/01/2025');
        assert.equal(f.textoPeriodo('2025-01-05', '2025-02-20'), 'up.periodo {"de":"05/01","ate":"20/02/2025"}');
        assert.equal(f.textoPeriodo('2024-12-20', '2025-01-10'), 'up.periodo {"de":"20/12/2024","ate":"10/01/2025"}');
        assert.equal(f.textoPeriodo(null, null), '');
    });
    test('mesesDoRelatorio: ano atual vai até hoje, ou até o último lançamento futuro', () => {
        const hoje = new Date();
        const ano = String(hoje.getFullYear());
        assert.equal(f.mesesDoRelatorio([], ano).length, hoje.getMonth() + 1);
        assert.equal(f.mesesDoRelatorio([{ dataGasto: `${ano}-12-10` }], ano).at(-1), `${ano}-12`);
        assert.equal(f.mesesDoRelatorio([], '2020').length, 12);
    });
});

describe('calcularOrcamento', () => {
    const categorias = [{ limiteAlerta: '300.00' }, { limiteAlerta: null }, { limiteAlerta: '200' }];
    const orcamentos = [{ mes: '2025-01', valor: '1500.00' }, { mes: '2025-06', valor: null }];

    test('vale o último orçamento definido até o mês', () => {
        assert.deepEqual(simples(f.calcularOrcamento(orcamentos, categorias, '2025-03')), { valor: 1500, origem: 'usuario' });
    });
    test('mês passado sem orçamento fica zerado', () => {
        assert.deepEqual(simples(f.calcularOrcamento([], categorias, '2000-01')), { valor: 0, origem: 'nenhum' });
        assert.deepEqual(simples(f.calcularOrcamento(orcamentos, categorias, '2025-07')), { valor: 0, origem: 'nenhum' });
    });
    test('mês atual ou futuro sem orçamento usa a soma dos limites', () => {
        assert.deepEqual(simples(f.calcularOrcamento(orcamentos, categorias, '2999-01')), { valor: 500, origem: 'categorias' });
        assert.deepEqual(simples(f.calcularOrcamento([], [], '2999-01')), { valor: 0, origem: 'nenhum' });
    });
});
