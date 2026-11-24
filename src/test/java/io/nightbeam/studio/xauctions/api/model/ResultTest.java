package io.nightbeam.studio.xauctions.api.model;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ResultTest {

    @Test
    void successCarriesItsValue() {
        Result<Integer> result = Result.success(5);
        assertTrue(result.isSuccess());
        assertEquals(5, result.getValue());
        assertEquals(Optional.of(5), result.toOptional());
        assertThrows(IllegalStateException.class, result::getError);
    }

    @Test
    void errorCarriesItsMessage() {
        Result<Integer> result = Result.error("Not enough money");
        assertFalse(result.isSuccess());
        assertEquals("Not enough money", result.getError());
        assertEquals(Optional.empty(), result.toOptional());
        IllegalStateException thrown = assertThrows(IllegalStateException.class, result::getValue);
        assertTrue(thrown.getMessage().contains("Not enough money"));
    }

    @Test
    void mapAndFlatMapOnlyRunOnSuccess() {
        assertEquals(10, Result.success(5).map(v -> v * 2).getValue());
        assertEquals("boom", Result.<Integer>error("boom").map(v -> v * 2).getError());
        assertEquals("too low", Result.success(5).flatMap(v -> Result.<Integer>error("too low")).getError());
        assertEquals("first", Result.<Integer>error("first").flatMap(v -> Result.success(v + 1)).getError());
    }

    @Test
    void callbacksFollowTheOutcome() {
        List<String> seen = new ArrayList<>();
        Result.success("ok").ifSuccess(seen::add);
        Result.success("ok").ifError(seen::add);
        Result.<String>error("bad").ifSuccess(seen::add);
        Result.<String>error("bad").ifError(seen::add);
        assertEquals(List.of("ok", "bad"), seen);
    }

    @Test
    void emptySuccessHasNoValue() {
        Result<Void> result = Result.success();
        assertTrue(result.isSuccess());
        assertEquals(Optional.empty(), result.toOptional());
    }
}
