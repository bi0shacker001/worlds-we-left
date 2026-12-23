package wwl.admission;
import java.lang.instrument.*;
import java.security.*;
/** Startup-only: exact class fingerprint, no retransformation or live patching. */
public final class Agent {
 public static void premain(String args,Instrumentation instrumentation){
  Guard.configure();
  instrumentation.addTransformer(new ClassFileTransformer(){
   @Override public byte[] transform(Module module,ClassLoader loader,String name,Class<?> cls,ProtectionDomain domain,byte[] bytes){
    if(!Transform.TARGET.equals(name))return null;
    try {
     byte[] changed=Transform.transform(bytes);
     Guard.markHookActive();
     System.out.println("WWL_ADMISSION exact Paper133 Moonrise pre-dequeue guard active");
     return changed;
    }catch(Throwable failure){
     // An Instrumentation transformer exception alone is ignored by class loading.
     // Explicit scratch/CI startup abort ensures no silently unprotected managed world.
     failure.printStackTrace(System.err);
     Runtime.getRuntime().halt(92);
     return null;
    }
   }
  },false);
 }
}
