package dev.devpartner.service;

import dev.devpartner.model.SkillIds;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.env.MockEnvironment;

import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.*;

/**
 * These tests check the comparison of two sorted sets of skills.
 * <p>Responsibility — Catch mistakes in confidence boundaries, alias handling and the Dice calculation.
 */
class SkillSimilarityTest {
    private final SkillPolicy policy = new SkillPolicy();

    @ParameterizedTest
    @CsvSource({"0,LOW","1,LOW","2,LOW","3,MODERATE","5,MODERATE","6,HIGH","10,HIGH","11,VERY_HIGH","30,VERY_HIGH"})
    void confidenceIsIndependentOfPercentage(int size, String band) {
        var ids = SkillIds.sorted(IntStream.range(0,size).mapToObj(i->"Tool"+i).toList());
        var result = policy.compareSorted(ids,ids);
        assertThat(result.shared()).isEqualTo(size);
        assertThat(result.similarity()).isEqualTo(size==0 ? 0d : 1d);
        assertThat(result.confidence()).isEqualTo(band);
        if (size==0) assertThat(result.percentage()).isNull();
    }

    @Test
    void canonicalNamesStayDistinctAndBothPointersCanSkipUnmatchedIds() {
        var a = SkillIds.sorted(List.of("JS","JavaScript","Docker","React","ReactJS","CSS"));
        var b = SkillIds.sorted(List.of("Java","C++","Javascript","REACT","TypeScript","[]"));
        assertThat(a).hasSize(4);
        var result = policy.compareSorted(a,b);
        assertThat(result.ids()).containsExactly("javascript","react");
        assertThat(result.percentage()).isEqualTo(400d/9);
        assertThat(policy.compareSorted(b,a).percentage()).isEqualTo(result.percentage());
        assertThat(policy.compareSorted(a,List.of()).similarity()).isZero();
        assertThat(policy.compareSorted(List.of(),b).canInvite()).isFalse();
    }

    @Test
    void weightsAreConfigurableAndRejectInvalidNumbers() {
        var env = new MockEnvironment().withProperty("discovery.weights.default","70,30");
        assertThat(new RankingWeights(env).points()).containsEntry("skills",70d).containsEntry("collaboration",30d);
        for (var invalid : List.of("0,0","1,2,3","50,20,15,15","50,NaN","105,-5","50,40")) {
            env.setProperty("discovery.weights.default",invalid);
            assertThatIllegalArgumentException().isThrownBy(()->new RankingWeights(env));
        }
    }
}
