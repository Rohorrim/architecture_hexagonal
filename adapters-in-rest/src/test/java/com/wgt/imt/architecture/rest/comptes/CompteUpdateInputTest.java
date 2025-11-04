package com.wgt.imt.architecture.rest.comptes;

import com.wgt.imt.architecture.business.common.model.TypeCompteEnum;
import com.wgt.imt.architecture.business.comptes.model.Compte;
import com.wgt.imt.architecture.business.comptes.model.Mouvement;
import com.wgt.imt.architecture.rest.comptes.model.input.CompteUpdateInput;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Un PATCH ne doit modifier que les champs envoyés : tout le reste du compte (historique,
 * identifiant du client propriétaire…) doit être conservé.
 */
class CompteUpdateInputTest {

    private final Compte alreadySaved = Compte.builder()
            .identifier(UUID.randomUUID())
            .clientIdentifier(UUID.randomUUID())
            .name("Courant")
            .type(TypeCompteEnum.COMPTE_COURANT)
            .solde(100.0)
            .historique(List.of(Mouvement.builder().message("Création du compte").build()))
            .build();

    @Test
    void shouldOnlyChangeSentFieldsAndKeepHistory() {
        final CompteUpdateInput input = new CompteUpdateInput();
        input.setSolde(-50.0);

        final Compte result = CompteUpdateInput.from(input, alreadySaved);

        assertEquals(-50.0, result.getSolde());
        assertEquals(alreadySaved.getName(), result.getName());
        assertEquals(alreadySaved.getType(), result.getType());
        assertEquals(alreadySaved.getIdentifier(), result.getIdentifier());
        assertEquals(alreadySaved.getClientIdentifier(), result.getClientIdentifier());
        assertEquals(alreadySaved.getHistorique(), result.getHistorique());
    }

    @Test
    void shouldKeepEverythingWhenNothingIsSent() {
        assertEquals(alreadySaved, CompteUpdateInput.from(new CompteUpdateInput(), alreadySaved));
    }
}
