package wwl.admission;
import java.security.*;
import java.util.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import static org.objectweb.asm.Opcodes.*;

/** Exact Paper 1.21.1 build133 Moonrise pre-dequeue patch; source-only prototype. */
public final class Transform {
 public static final String TARGET="ca/spottedleaf/moonrise/patches/chunk_system/player/RegionizedPlayerChunkLoader$PlayerChunkLoaderData";
 public static final String EXPECTED_SHA="9650420f19109463258c410e109da1f470d861c2ac77e672982ede4394b6a3ac";
 private static final String QUEUE="it/unimi/dsi/fastutil/longs/LongHeapPriorityQueue";
 private static final String WORLD="net/minecraft/server/level/ServerLevel";
 private static final String LEVEL="net/minecraft/world/level/Level";
 private static final String CRAFT_WORLD="org/bukkit/craftbukkit/CraftWorld";
 private static final String GUARD="wwl/admission/Guard";
 private Transform(){}
 public static byte[] transform(byte[] bytes)throws Exception {
  String sha=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
  if(!EXPECTED_SHA.equals(sha))throw new IllegalArgumentException("unknown exact loader class hash "+sha);
  ClassReader reader=new ClassReader(bytes);ClassNode node=new ClassNode(ASM9);reader.accept(node,0);
  require(TARGET.equals(node.name),"wrong class");
  MethodNode method=node.methods.stream().filter(m->m.name.equals("updateQueues")&&m.desc.equals("(J)V")).reduce((a,b)->{throw new IllegalStateException("duplicate updateQueues");}).orElseThrow();
  List<MethodInsnNode> sendCalls=new ArrayList<>();
  for(AbstractInsnNode n:method.instructions)if(n instanceof MethodInsnNode m&&is(m,TARGET,"sendChunk","(II)V"))sendCalls.add(m);
  require(sendCalls.size()==1,"expected one Moonrise send call");
  AbstractInsnNode send=sendCalls.get(0);
  AbstractInsnNode z=prev(send),x=prev(z),self=prev(x),pop=prev(self),dequeue=prev(pop),field=prev(dequeue),anchor=prev(field);
  require(var(z,ILOAD,25)&&var(x,ILOAD,24)&&var(self,ALOAD,0),"changed send coordinates");
  require(pop.getOpcode()==POP2&&dequeue instanceof MethodInsnNode d&&is(d,QUEUE,"dequeueLong","()J"),"changed dequeue sequence");
  require(field instanceof FieldInsnNode f&&f.getOpcode()==GETFIELD&&f.owner.equals(TARGET)&&f.name.equals("sendQueue")&&f.desc.equals("L"+QUEUE+";"),"changed send queue field");
  require(var(anchor,ALOAD,0),"changed predequeue anchor");
  // Validate the existing final flush/return branch target used by native
  // not-ready/tick-thread checks; never add a queue entry/remove a ticket.
  AbstractInsnNode last=method.instructions.getLast();
  while(last!=null&&last.getOpcode()<0)last=last.getPrevious();
  require(last!=null&&last.getOpcode()==RETURN,"expected final native return");
  AbstractInsnNode flush=prev(last),flushSelf=prev(flush);
  require(flush instanceof MethodInsnNode m&&is(m,TARGET,"flushDelayedTicketOps","()V")&&var(flushSelf,ALOAD,0),"final flush path changed");
  Set<LabelNode> incoming=new HashSet<>();
  for(AbstractInsnNode n:method.instructions)if(n instanceof JumpInsnNode j)incoming.add(j.label);
  LabelNode target=null;
  for(AbstractInsnNode n=flushSelf.getPrevious();n!=null&&n.getOpcode()<0;n=n.getPrevious()){
   if(n instanceof LabelNode l&&incoming.contains(l)){require(target==null||target==l,"ambiguous native flush label");target=l;}
  }
  require(target!=null,"missing existing native not-ready branch target");
  // Native offset1057 calls postProcessGeneration after testing the
  // done flag. Intercept its ALOAD 26 receiver at 1055 before any effect.
  List<MethodInsnNode> postCalls=new ArrayList<>();
  for(AbstractInsnNode n:method.instructions)if(n instanceof MethodInsnNode m&&is(m,"net/minecraft/world/level/chunk/LevelChunk","postProcessGeneration","()V"))postCalls.add(m);
  require(postCalls.size()==1,"expected one native postprocess call");
  AbstractInsnNode postAnchor=prev(postCalls.get(0)),doneBranch=prev(postAnchor),doneCall=prev(doneBranch),doneReceiver=prev(doneCall);
  require(var(postAnchor,ALOAD,26)&&doneBranch instanceof JumpInsnNode j&&j.getOpcode()==IFNE&&
   doneCall instanceof MethodInsnNode d&&is(d,"ca/spottedleaf/moonrise/patches/chunk_system/level/chunk/ChunkSystemLevelChunk","moonrise$isPostProcessingDone","()Z")&&var(doneReceiver,ALOAD,26),"native pre-postprocess shape changed");
  InsnList pre=new InsnList();
  pre.add(new VarInsnNode(ALOAD,0));
  pre.add(new FieldInsnNode(GETFIELD,TARGET,"world","L"+WORLD+";"));
  pre.add(new MethodInsnNode(INVOKEVIRTUAL,LEVEL,"getWorld","()L"+CRAFT_WORLD+";",false));
  pre.add(new InsnNode(DUP));
  pre.add(new MethodInsnNode(INVOKEVIRTUAL,CRAFT_WORLD,"getName","()Ljava/lang/String;",false));
  pre.add(new InsnNode(SWAP));
  pre.add(new MethodInsnNode(INVOKEVIRTUAL,CRAFT_WORLD,"getUID","()Ljava/util/UUID;",false));
  pre.add(new VarInsnNode(ILOAD,24));pre.add(new VarInsnNode(ILOAD,25));pre.add(new VarInsnNode(ALOAD,26));
  pre.add(new MethodInsnNode(INVOKESTATIC,GUARD,"canPostprocess","(Ljava/lang/String;Ljava/util/UUID;IILjava/lang/Object;)Z",false));
  pre.add(new JumpInsnNode(IFEQ,target));
  method.instructions.insertBefore(postAnchor,pre);
  // At exact offset1091 (after postProcessGeneration and its native queue
  // revalidation), intercept before offset1095 dequeue, with empty operand stack.
  InsnList guard=new InsnList();
  guard.add(new VarInsnNode(ALOAD,0));
  guard.add(new FieldInsnNode(GETFIELD,TARGET,"world","L"+WORLD+";"));
  guard.add(new MethodInsnNode(INVOKEVIRTUAL,LEVEL,"getWorld","()L"+CRAFT_WORLD+";",false));
  guard.add(new InsnNode(DUP));
  guard.add(new MethodInsnNode(INVOKEVIRTUAL,CRAFT_WORLD,"getName","()Ljava/lang/String;",false));
  guard.add(new InsnNode(SWAP));
  guard.add(new MethodInsnNode(INVOKEVIRTUAL,CRAFT_WORLD,"getUID","()Ljava/util/UUID;",false));
  guard.add(new VarInsnNode(ILOAD,24));
  guard.add(new VarInsnNode(ILOAD,25));
  guard.add(new MethodInsnNode(INVOKESTATIC,GUARD,"canSend","(Ljava/lang/String;Ljava/util/UUID;II)Z",false));
  guard.add(new JumpInsnNode(IFEQ,target));
  method.instructions.insertBefore(anchor,guard);
  // Max stack recomputed; original StackMap frames remain intact. New
  // empty-stack conditional branch targets the pre-existing native label.
  // No ClassWriter.COMPUTE_FRAMES / no NMS classloader hierarchy lookup.
  ClassWriter writer=new ClassWriter(reader,ClassWriter.COMPUTE_MAXS);node.accept(writer);return writer.toByteArray();
 }
 static boolean is(MethodInsnNode m,String owner,String n,String d){return m.owner.equals(owner)&&m.name.equals(n)&&m.desc.equals(d);}
 static boolean var(AbstractInsnNode n,int opcode,int i){return n instanceof VarInsnNode v&&n.getOpcode()==opcode&&v.var==i;}
 static AbstractInsnNode prev(AbstractInsnNode n){for(AbstractInsnNode p=n.getPrevious();p!=null;p=p.getPrevious())if(p.getOpcode()>=0)return p;throw new IllegalStateException("short instruction sequence");}
 static void require(boolean q,String why){if(!q)throw new IllegalStateException(why);}
}
