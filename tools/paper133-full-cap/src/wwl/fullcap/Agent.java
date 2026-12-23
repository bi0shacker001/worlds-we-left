package wwl.fullcap;
import java.lang.instrument.*;
import java.security.*;
import java.util.HexFormat;
import org.objectweb.asm.*;
/** Paper133 byte-exact ASM cap proof. Only updatePendingStatus, before compare/store. */
public final class Agent{
 static final String OWNER="ca/spottedleaf/moonrise/patches/chunk_system/scheduling/NewChunkHolder";
 static final String STATUS="net/minecraft/server/level/FullChunkStatus";
 static final String PIN="f4d6f20da1a437374654ec3854c9a39f5abea91a5ac77da2ab163386993f752a";
 public static void premain(String args,Instrumentation inst){
  inst.addTransformer(new ClassFileTransformer(){
   @Override public byte[] transform(Module m,ClassLoader loader,String name,Class<?> c,ProtectionDomain pd,byte[] raw){
    if(!OWNER.equals(name))return null;
    try{
     String hash=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(raw));
     if(!PIN.equals(hash))throw new IllegalStateException("NewChunkHolder class pin mismatch "+hash);
     ClassReader cr=new ClassReader(raw);ClassWriter cw=new ClassWriter(cr,ClassWriter.COMPUTE_MAXS);
     int[] counts={0,0,0};
     cr.accept(new ClassVisitor(Opcodes.ASM9,cw){
      @Override public MethodVisitor visitMethod(int access,String method,String desc,String sig,String[] ex){
       MethodVisitor mv=super.visitMethod(access,method,desc,sig,ex);
       if(!method.equals("updatePendingStatus")||!desc.equals("()Z"))return mv;
       counts[0]++;
       return new MethodVisitor(Opcodes.ASM9,mv){
        @Override public void visitFieldInsn(int opcode,String owner,String field,String descriptor){
         if(owner.equals(OWNER)&&field.equals("pendingFullChunkStatus")&&descriptor.equals("L"+STATUS+";")){
          if(opcode==Opcodes.GETFIELD){
           counts[1]++;
           // Exact pinned old bytecode offset 58: stack already has holder,
           // computed desired state is local 2. Replace local 2 before both
           // native comparison and subsequent native PUTFIELD.
           super.visitVarInsn(Opcodes.ALOAD,0);super.visitVarInsn(Opcodes.ALOAD,2);
           super.visitMethodInsn(Opcodes.INVOKESTATIC,"wwl/fullcap/FullCapBridge","cap","(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;",false);
           super.visitTypeInsn(Opcodes.CHECKCAST,STATUS);super.visitVarInsn(Opcodes.ASTORE,2);
          }else if(opcode==Opcodes.PUTFIELD)counts[2]++;
         }
         super.visitFieldInsn(opcode,owner,field,descriptor);
        }
       };
      }
     },0);
     if(counts[0]!=1||counts[1]!=1||counts[2]!=1)throw new IllegalStateException("unexpected status cap hook shape");
     FullCapBridge.markHookActive();
     System.out.println("WWL FULL-cap exact hook installed "+hash);
     return cw.toByteArray();
    }catch(Throwable t){t.printStackTrace();Runtime.getRuntime().halt(92);return null;}
   }
  });
 }
}
