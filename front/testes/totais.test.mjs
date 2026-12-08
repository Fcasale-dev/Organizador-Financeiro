// Mesmo arquivo do TotaisIguaisAoFrontTest (Java): se um lado mudar a regra, um dos dois testes quebra.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import vm from 'node:vm';
import { carregarFront, ler } from './carregar-front.mjs';

const centavos = valor => Math.round(valor * 100);

test('relatório da tela dá os mesmos totais que o back-end', () => {
    const dados = JSON.parse(ler('../back-end/finance-api/src/test/resources/regras/totais-ficticios.json'));
    const front = carregarFront('global.js', 'resumo.js');
    front.dados = dados;

    // Mesmo caminho do reports.js.
    const { meses, categorias } = JSON.parse(vm.runInContext(`JSON.stringify((() => {
        const ano = String(dados.ano);
        const doAno = dados.transacoes.filter(t => t.dataGasto.startsWith(ano));
        const somadas = semFaturaDuplicada(apenasConfirmadas(dados.transacoes)).filter(t => t.dataGasto.startsWith(ano));
        return {
            meses: resumoMesAMes(somadas, mesesDoRelatorio(doAno, ano)),
            categorias: gastosPorCategoria(somadas, dados.categorias)
        };
    })())`, front));

    const esperado = dados.esperado;
    assert.deepEqual(
        Object.fromEntries(meses.map(m => [m.mes, [centavos(m.entrou), centavos(m.saiu)]])),
        Object.fromEntries(Object.entries(esperado.meses).map(([mes, v]) => [mes, [centavos(v.entrou), centavos(v.saiu)]])));
    assert.equal(centavos(meses.reduce((s, m) => s + m.entrou, 0)), centavos(esperado.entrou));
    assert.equal(centavos(meses.reduce((s, m) => s + m.saiu, 0)), centavos(esperado.saiu));
    assert.deepEqual(
        categorias.map(c => [c.nome, centavos(c.total)]),
        esperado.categorias.map(c => [c.nome, centavos(c.total)]));
});
