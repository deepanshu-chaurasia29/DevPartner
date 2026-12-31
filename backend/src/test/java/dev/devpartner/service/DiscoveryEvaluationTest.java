package dev.devpartner.service;

import dev.devpartner.dto.DiscoveryQuery;
import dev.devpartner.model.*;
import dev.devpartner.repo.ProfileRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import java.util.stream.IntStream;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * This local evaluation uses human-readable synthetic examples with fixed relevance grades.
 * <p>Responsibility — Measure the top ten results for three tasks without using real students or training on the labels.
 */
@SpringBootTest
@Transactional
class DiscoveryEvaluationTest {
    @Autowired DiscoveryService discovery;
    @Autowired ProfileRepository profiles;
    private final String campus = "Labelled-"+UUID.randomUUID();

    /** A test case. Responsibility — Keep independent relevance grades beside each synthetic student's evidence. */
    record Example(String skills,String open,String needs,String learning,String availability,int coding,int project,int study) {}

    private static final String CODE="Coding partners", BUILD="Project collaboration", STUDY="Study partners";
    private static final String WE="Weekends", EV="Evenings", FLEX="Flexible";
    private static final List<Example> LABELS=List.of(
        new Example("Java,Git,SpringBoot",CODE,"Docker","Algorithms",WE,3,0,2),
        new Example("Java,Git,Docker",CODE,"Python","Networks",EV,2,0,0),
        new Example("Java,SpringBoot",BUILD,"React","SQL",WE,2,0,0),
        new Example("Java,Python",STUDY,"","Algorithms",WE,2,0,3),
        new Example("JavaScript,React",BUILD,"Backend","Design",WE,0,3,0),
        new Example("React,Git",BUILD,"SpringBoot","Web",FLEX,0,3,0),
        new Example("React,TypeScript",CODE,"Backend","Algorithms",EV,0,2,1),
        new Example("React,HTML",BUILD,"","Design",EV,0,2,0),
        new Example("JavaScript,Vue.js",BUILD,"Java","Networks",WE,0,1,0),
        new Example("Java,React",BUILD,"Git","Algorithms",FLEX,1,3,2),
        new Example("Kotlin,Java",CODE,"React","Algorithms",FLEX,2,0,2),
        new Example("Python,Git",STUDY,"","Algorithms",WE,0,0,3),
        new Example("C++,Python",STUDY,"Java","Algorithms",EV,0,0,2),
        new Example("C++,Rust",STUDY,"","Data structures",WE,0,0,2),
        new Example("Java,Git",STUDY,"","Data structures",WE,1,0,3),
        new Example("SpringBoot,Java,Git",CODE,"","Data structures",WE,3,0,2),
        new Example("SQL,Java",CODE,"","Databases",WE,2,0,0),
        new Example("JavaScript,React,Git",STUDY,"Java","Algorithms",WE,0,2,3),
        new Example("React,Python",BUILD,"API","Data structures",WE,0,2,1),
        new Example("Java,SpringBoot",CODE,"React","Web",WE,3,0,0),
        new Example("React,JavaScript",BUILD,"Backend","Web",EV,0,3,0),
        new Example("C,Java",CODE,"","Networks",FLEX,2,0,0),
        new Example("Docker,Linux",BUILD,"Python","Systems",EV,0,0,0),
        new Example("C,Git",STUDY,"","Algorithms",WE,0,0,3));

    private Profile seed(int index,Example example) {
        var p=new Profile(new AccountIdentity("github","fixture-"+UUID.randomUUID(),"Sample "+index,"sample"+index,null));
        ReflectionTestUtils.setField(p,"publicId",UUID.nameUUIDFromBytes(("dp-ranking-"+index).getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        p.replaceSkills(List.of(example.skills().split(",")));
        p.setStudent(new StudentDetails(Map.of("college",campus,"availability",example.availability(),"needs",example.needs(),
                "learning",example.learning()), List.of(example.open()),List.of(),List.of(),List.of()));
        return profiles.save(p);
    }

    @Test
    void evaluateTopTen() {
        var owner=seed(100,new Example("Java,SpringBoot,Git",BUILD,"React","Algorithms, Data structures",WE,0,0,0));
        Map<UUID,Integer> indices=new HashMap<>();
        for(int i=0;i<LABELS.size();i++) indices.put(seed(i,LABELS.get(i)).getPublicId(),i);
        profiles.flush();
        double[] sum=new double[3];
        for (String mode:List.of("CODING","PROJECT","STUDY")) {
            var query = new DiscoveryQuery(mode,"","","","",campus,"","","","","",0,0);
            var results=discovery.search(owner.getAccountId(),query).results().stream().limit(10).toList();
            List<Integer> labels=LABELS.stream().map(row->switch(mode){
                case "CODING" -> row.coding();
                case "PROJECT" -> row.project();
                default -> row.study();
            }).toList();
            var ranked=results.stream().map(r->labels.get(indices.get(r.developerKey()))).toList();
            var ideal=labels.stream().sorted(Comparator.reverseOrder()).limit(10).toList();
            int hits=(int)ranked.stream().filter(n->n>0).count();
            var precision=hits/10d;
            var recall=(double)hits/labels.stream().filter(n->n>0).count();
            var ndcg=dcg(ranked)/dcg(ideal);
            sum[0]+=precision; sum[1]+=recall; sum[2]+=ndcg;
            System.out.printf(Locale.ROOT,"TOP10 %s precision=%.4f recall=%.4f ndcg=%.4f grades=%s%n",
                    mode,precision,recall,ndcg,ranked);
            assertThat(ranked).hasSize(10);
            assertThat(ndcg).isBetween(0.0,1.0);
            // Guard each intention separately so a good coding result cannot mask poor project matches.
            int minimumHits = mode.equals("CODING") ? 8 : 6;
            double floor = switch (mode) {
                case "CODING" -> .80;
                case "PROJECT" -> .70;
                default -> .60;
            };
            assertThat(hits).as(mode).isGreaterThanOrEqualTo(minimumHits);
            assertThat(ndcg).as(mode).isGreaterThanOrEqualTo(floor);
        }
        System.out.printf(Locale.ROOT,"TOP10 mean precision=%.4f recall=%.4f ndcg=%.4f%n",sum[0]/3,sum[1]/3,sum[2]/3);
    }

    private double dcg(List<Integer> grades) {
        return IntStream.range(0,grades.size()).mapToDouble(i->
                (Math.pow(2,grades.get(i))-1)*Math.log(2)/Math.log(i+2)).sum();
    }
}
