package net.bedrocknative.protocol;

import java.util.List;
import org.jspecify.annotations.Nullable;

public final class BedrockProtocols {
   public static final BedrockProtocol V26_52 = new BedrockProtocol(2193, "1.26.52", "26.50-26.52", "bedrock-26.50", CodecFixes::v2193);
   public static final BedrockProtocol V26_63 = new BedrockProtocol(2225, "1.26.63", "26.60-26.63", "bedrock-26.60", CodecFixes::v2225);
   public static final BedrockProtocol V26_70 = new BedrockProtocol(2259, "1.26.70", "26.70", "bedrock-26.70", CodecFixes::v2259);
   private static final List<BedrockProtocol> NEWEST_FIRST = List.of(V26_70, V26_63, V26_52);
   private static final List<BedrockProtocol> OLDEST_FIRST = List.of(V26_52, V26_63, V26_70);

   private BedrockProtocols() {
   }

   public static List<BedrockProtocol> all() {
      return NEWEST_FIRST;
   }

   public static List<BedrockProtocol> oldestFirst() {
      return OLDEST_FIRST;
   }

   public static BedrockProtocol latest() {
      return NEWEST_FIRST.getFirst();
   }

   public static @Nullable BedrockProtocol exact(int protocol) {
      for (BedrockProtocol candidate : NEWEST_FIRST) {
         if (candidate.protocol() == protocol) {
            return candidate;
         }
      }

      return null;
   }

   public static BedrockProtocol forPong(int protocol) {
      BedrockProtocol exact = exact(protocol);
      return exact != null ? exact : latest();
   }

   public static String describe(int protocol) {
      BedrockProtocol exact = exact(protocol);
      return exact != null ? exact.shownVersion() : "protocol " + protocol;
   }
}
