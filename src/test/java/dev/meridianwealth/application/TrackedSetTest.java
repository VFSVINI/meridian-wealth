package dev.meridianwealth.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;

class TrackedSetTest {
    @Test void addingBeyondTheCeilingEvictsTheOldestFirstAndInOrder() {
        TrackedSet t = new TrackedSet(3);
        assertThat(t.add("A")).isEmpty();
        assertThat(t.add("B")).isEmpty();
        assertThat(t.add("C")).isEmpty();
        assertThat(t.add("D")).containsExactly("A");
        assertThat(t.size()).isEqualTo(3);
        assertThat(t.contains("A")).isFalse();
        assertThat(t.contains("D")).isTrue();
    }

    @Test void touchingMovesASymbolToTheMostRecentSoItSurvivesTheNextEviction() {
        TrackedSet t = new TrackedSet(3);
        t.add("A");
        t.add("B");
        t.add("C");
        assertThat(t.touch("A")).isTrue();
        assertThat(t.add("D")).as("o mais antigo agora é o B").containsExactly("B");
        assertThat(t.contains("A")).isTrue();
        assertThat(t.touch("NAO_ESTAVA")).isFalse();
        assertThat(t.size()).isEqualTo(3);
    }

    @Test void addingASymbolThatIsAlreadyThereOnlyRefreshesItAndNeverEvictsAnything() {
        TrackedSet t = new TrackedSet(2);
        t.add("A");
        t.add("B");
        assertThat(t.add("A")).isEmpty();
        assertThat(t.size()).isEqualTo(2);
        assertThat(t.add("C")).as("agora o B é o mais antigo").containsExactly("B");
    }

    @Test void aSmallCeilingEvictsSeveralAtOnceWhenItIsExceededByMoreThanOne() {
        TrackedSet t = new TrackedSet(1);
        t.add("A");
        List<String> out = t.add("B");
        assertThat(out).containsExactly("A");
        assertThat(t.size()).isEqualTo(1);
    }

    @Test void theCeilingMustBeAtLeastOne() {
        assertThatThrownBy(() -> new TrackedSet(0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new TrackedSet(-3)).isInstanceOf(IllegalArgumentException.class);
        assertThat(new TrackedSet(1).size()).isZero();
    }
}
