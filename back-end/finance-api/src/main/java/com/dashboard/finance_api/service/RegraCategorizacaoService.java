package com.dashboard.finance_api.service;

import com.dashboard.finance_api.entity.Categorias;
import com.dashboard.finance_api.entity.RegraCategorizacao;
import com.dashboard.finance_api.entity.Usuario;
import com.dashboard.finance_api.repository.RegraCategorizacaoRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.text.Normalizer;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

@Service
public class RegraCategorizacaoService {
    @Autowired
    private RegraCategorizacaoRepository regraRepository;

    // ENVIADO/RECEBIDO ficam de fora de propósito: Pix enviado e recebido da mesma pessoa são coisas diferentes.
    private static final Set<String> PALAVRAS_GENERICAS = Set.of(
            "PAGAMENTO", "PAGTO", "PGTO", "BOLETO", "BOLETOS", "TITULO", "TITULOS", "COMPRA", "COMPRAS",
            "CARTAO", "DEBITO", "CREDITO", "OUTROS", "OUTRAS", "BANCO", "BANCOS", "CONTA", "VIA", "INTERNET",
            "APP", "ONLINE", "DOS", "DAS", "COM", "PARA", "POR", "LTDA", "EIRELI", "NACIONAL", "INTERNACIONAL");

    public void aprenderRegra(Usuario usuario, String descricao, Categorias categoria) {
        if (usuario == null || descricao == null || descricao.isBlank() || categoria == null) return;

        String padrao = normalizar(descricao);
        if (padrao.isEmpty()) return;

        Optional<RegraCategorizacao> existente = regraRepository.findByUsuarioAndPadraoTexto(usuario, padrao);
        RegraCategorizacao regra = existente.orElse(new RegraCategorizacao());
        regra.setUsuario(usuario);
        regra.setPadraoTexto(padrao);
        regra.setCategoria(categoria);
        regraRepository.save(regra);

        Set<String> palavras = palavrasDaRegra(padrao);
        if (palavras.isEmpty()) return;
        for (RegraCategorizacao outra : regraRepository.findByUsuario(usuario)) {
            if (outra != regra && !outra.getPadraoTexto().equals(padrao)
                    && palavras.equals(palavrasDaRegra(outra.getPadraoTexto()))
                    && (outra.getCategoria() == null || !java.util.Objects.equals(categoria.getId(), outra.getCategoria().getId()))) {
                outra.setCategoria(categoria);
                regraRepository.save(outra);
            }
        }
    }

    public void esquecerRegra(Usuario usuario, String descricao) {
        if (usuario == null || descricao == null || descricao.isBlank()) return;
        String padrao = normalizar(descricao);
        if (padrao.isEmpty()) return;
        regraRepository.findByUsuarioAndPadraoTexto(usuario, padrao).ifPresent(regraRepository::delete);
        Set<String> palavras = palavrasDaRegra(padrao);
        if (palavras.isEmpty()) return;
        regraRepository.findByUsuario(usuario).stream()
                .filter(outra -> palavras.equals(palavrasDaRegra(outra.getPadraoTexto())))
                .forEach(regraRepository::delete);
    }

    public Categorias tentarCategorizarAutomaticamente(Usuario usuario, String descricao) {
        if (usuario == null || descricao == null || descricao.isBlank()) return null;

        String descNormalizada = normalizar(descricao);
        Set<String> palavrasDaDescricao = palavras(descNormalizada);
        List<RegraCategorizacao> regras = regraRepository.findByUsuario(usuario);

        return regras.stream()
                .filter(r -> serve(r, descNormalizada, palavrasDaDescricao))
                .max(Comparator.comparingInt((RegraCategorizacao r) -> palavrasDaRegra(r.getPadraoTexto()).size())
                        .thenComparingInt(r -> r.getPadraoTexto().length())
                        .thenComparing(RegraCategorizacao::getId, Comparator.nullsFirst(Comparator.naturalOrder())))
                .map(RegraCategorizacao::getCategoria)
                .orElse(null);
    }

    public static boolean parecida(String descricaoModelo, String outraDescricao) {
        if (descricaoModelo == null || outraDescricao == null) return false;
        String modelo = normalizar(descricaoModelo);
        String outra = normalizar(outraDescricao);
        if (modelo.isEmpty()) return false;
        Set<String> daModelo = palavrasDaRegra(modelo);
        return daModelo.isEmpty() ? outra.equals(modelo) : palavras(outra).containsAll(daModelo);
    }

    private static boolean serve(RegraCategorizacao regra, String descNormalizada, Set<String> palavrasDaDescricao) {
        String padrao = regra.getPadraoTexto();
        if (padrao == null || padrao.isEmpty()) return false;
        Set<String> daRegra = palavrasDaRegra(padrao);
        return daRegra.isEmpty() ? descNormalizada.equals(padrao) : palavrasDaDescricao.containsAll(daRegra);
    }

    private static Set<String> palavras(String textoNormalizado) {
        Set<String> resultado = new LinkedHashSet<>();
        for (String palavra : textoNormalizado.split("[^A-Z0-9]+")) {
            if (!palavra.isEmpty()) resultado.add(palavra);
        }
        return resultado;
    }

    static Set<String> palavrasDaRegra(String padraoNormalizado) {
        Set<String> resultado = new LinkedHashSet<>();
        for (String palavra : palavras(padraoNormalizado)) {
            if (palavra.length() >= 3 && !palavra.matches("\\d+") && !PALAVRAS_GENERICAS.contains(palavra)) {
                resultado.add(palavra);
            }
        }
        return resultado;
    }

    static String normalizar(String texto) {
        String semAcento = Normalizer.normalize(texto, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return semAcento.toUpperCase()
                .replaceAll("\\((COMPRA EM|PURCHASED ON) [^)]*\\)", "")
                .replaceAll("\\b\\d{1,2}/\\d{1,2}(/\\d{2,4})?\\b", "")
                .replaceAll("\\s+", " ")
                .trim();
    }
}
