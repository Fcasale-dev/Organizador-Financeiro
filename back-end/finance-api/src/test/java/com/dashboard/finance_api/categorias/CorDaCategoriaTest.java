package com.dashboard.finance_api.categorias;

import com.dashboard.finance_api.entity.Categorias;
import com.dashboard.finance_api.entity.Usuario;
import com.dashboard.finance_api.repository.CategoriasRepository;
import com.dashboard.finance_api.service.CategoriasService;
import com.dashboard.finance_api.util.ErroNegocio;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CorDaCategoriaTest {

    private final CategoriasService service = new CategoriasService();
    private final Usuario usuario = new Usuario();

    @BeforeEach
    void preparar() {
        CategoriasRepository repositorio = mock(CategoriasRepository.class);
        when(repositorio.findByUsuarioOrderByNomeCategoriaAsc(any())).thenReturn(List.of(
                new Categorias(1L, "Mercado", BigDecimal.ZERO, "#EAB308"),
                new Categorias(2L, "Stream", BigDecimal.ZERO, "#ef4444")));
        ReflectionTestUtils.setField(service, "categoriasRepository", repositorio);
    }

    @Test
    void corDeOutraCategoriaEBarradaSemDiferenciarMaiuscula() {
        assertThatThrownBy(() -> service.exigirCorLivre(usuario, "#eab308", null))
                .isInstanceOf(ErroNegocio.class)
                .satisfies(e -> assertThat(((ErroNegocio) e).getChave()).isEqualTo("categoria.cor.em.uso"));
    }

    @Test
    void corLivreOuDaPropriaCategoriaPassa() {
        assertThatCode(() -> service.exigirCorLivre(usuario, "#123456", null)).doesNotThrowAnyException();
        assertThatCode(() -> service.exigirCorLivre(usuario, "#ef4444", 2L)).doesNotThrowAnyException();
    }
}
