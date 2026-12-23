import com.oniimediaworks.wwlboundary.registry.ObservedStages;
import java.util.List;
public final class ObservedStagesTest{
 public static void main(String[] a){
  test(List.of(),false,ObservedStages.Classification.NO_DIRECT_USAGE_OBSERVED);
  test(List.of("vegetal_decoration","vegetal_decoration"),false,ObservedStages.Classification.DIRECT_SINGLE_STAGE);
  test(List.of("underground_ores","vegetal_decoration"),false,ObservedStages.Classification.DIRECT_MULTIPLE_STAGES);
  test(List.of("vegetal_decoration"),true,ObservedStages.Classification.UNKNOWN_UNKEYED_OR_INCOMPLETE);
  System.out.println("Observed registry stages remain evidence only; multi-stage/inline unknown classification passed.");
 }
 static void test(List<String> s,boolean incomplete,ObservedStages.Classification expected){if(ObservedStages.classify(s,incomplete)!=expected)throw new AssertionError();}
}
