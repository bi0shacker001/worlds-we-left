package wwl.admission;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import static org.objectweb.asm.Opcodes.*;

public final class TransformTest {
 public static void main(String[] args)throws Exception {
  byte[] original;
  try(ZipFile z=new ZipFile(args[0])){original=z.getInputStream(z.getEntry(Transform.TARGET+".class")).readAllBytes();}
  byte[] patched=Transform.transform(original);MethodNode m=method(patched),old=method(original);
  int guards=0,pre=0,send=0,dequeues=0;JumpInsnNode branch=null;MethodInsnNode dequeue=null;
  for(AbstractInsnNode n:m.instructions){
   if(n instanceof MethodInsnNode i){
    if(i.owner.equals("wwl/admission/Guard")&&i.name.equals("canSend")){
     guards++;if(!(next(i) instanceof JumpInsnNode j)||j.getOpcode()!=IFEQ)throw new AssertionError("guard not boolean branch");branch=j;
    }
    if(i.owner.equals("wwl/admission/Guard")&&i.name.equals("canPostprocess")){
     pre++;if(!(next(i) instanceof JumpInsnNode j)||j.getOpcode()!=IFEQ||!Transform.var(next(j),ALOAD,26)||!(next(next(j)) instanceof MethodInsnNode call)||!call.name.equals("postProcessGeneration"))throw new AssertionError("prepostprocess guard position");
    }
    if(i.owner.equals(Transform.TARGET)&&i.name.equals("sendChunk"))send++;
    if(i.name.equals("dequeueLong")&&i.getPrevious()!=null)dequeues++;
   }
  }
  if(guards!=1||pre!=1||send!=1||branch==null)throw new AssertionError("wrong transformed call counts");
  AbstractInsnNode n=next(branch);
  if(!Transform.var(n,ALOAD,0)||!(next(n) instanceof FieldInsnNode f)||!f.name.equals("sendQueue"))throw new AssertionError("guard not immediately before send queue");
  AbstractInsnNode q=next(next(n));
  if(!(q instanceof MethodInsnNode d)||!d.name.equals("dequeueLong"))throw new AssertionError("dequeue not preserved");
  AbstractInsnNode dest=next(branch.label);
  if(!Transform.var(dest,ALOAD,0)||!(next(dest) instanceof MethodInsnNode flush)||!flush.name.equals("flushDelayedTicketOps")||next(flush).getOpcode()!=RETURN)throw new AssertionError("not existing flush return path");
  if(realCount(m)!=realCount(old)+23)throw new AssertionError("unexpected instruction edits");
  byte[] wrong=original.clone();wrong[wrong.length-1]^=1;
  try{Transform.transform(wrong);throw new AssertionError("bad class hash accepted");}catch(IllegalArgumentException expected){}
  System.out.println("PASS transform shape/hash; actual JVM verification/runtime scheduling still untested");
 }
 static int realCount(MethodNode m){int n=0;for(AbstractInsnNode i:m.instructions)if(i.getOpcode()>=0)n++;return n;}
 static AbstractInsnNode next(AbstractInsnNode n){for(AbstractInsnNode p=n.getNext();p!=null;p=p.getNext())if(p.getOpcode()>=0)return p;throw new AssertionError("short method");}
 static MethodNode method(byte[] bytes){ClassNode c=new ClassNode();new ClassReader(bytes).accept(c,0);return c.methods.stream().filter(m->m.name.equals("updateQueues")&&m.desc.equals("(J)V")).findFirst().orElseThrow();}
}
