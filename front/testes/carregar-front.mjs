import { readFileSync } from 'node:fs';
import vm from 'node:vm';

const raiz = new URL('../', import.meta.url);
export const ler = caminho => readFileSync(new URL(caminho, raiz), 'utf8');

// Roda os scripts como o navegador (globais compartilhadas); só o mínimo de DOM que o topo do global.js usa.
export function carregarFront(...arquivos) {
    const contexto = vm.createContext({
        localStorage: { getItem: () => '{}' },
        window: { location: { replace() {}, pathname: '/reports.html' } },
        document: { addEventListener() {} },
        LOCALE_FORMATO: 'pt-BR',
        t: (chave, valores) => (valores ? `${chave} ${JSON.stringify(valores)}` : chave)
    });
    for (const arquivo of arquivos) vm.runInContext(ler(`js/${arquivo}`), contexto, { filename: arquivo });
    return contexto;
}

// Objetos criados dentro do vm têm outro protótipo; o deepEqual estrito só compara depois de normalizar.
export const simples = valor => JSON.parse(JSON.stringify(valor));
