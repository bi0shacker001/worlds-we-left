package wwl.admission;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
public final class GuardTest {
 public static void main(String[] args)throws Exception{
  System.setProperty("wwl.admission.managed-worlds","firstlight-scratch,other-managed");
  Guard.configure();UUID a=UUID.randomUUID(),b=UUID.randomUUID();
  if(Guard.canSend("firstlight-scratch",a,0,0)||!Guard.canSend("unmanaged",b,0,0)||Guard.canSend("other-managed",b,0,0))throw new AssertionError("scope");
  if(!Guard.canPostprocess("unmanaged",b,0,0,null)||Guard.canPostprocess("firstlight-scratch",a,0,0,null))throw new AssertionError("dry scope");
  AtomicBoolean committed=new AtomicBoolean();try(var reg=Guard.register("firstlight-scratch",a,(x,z)->x==-4&&z==22&&committed.get())){
   if(Guard.canPostprocess("firstlight-scratch",a,-4,22,null))throw new AssertionError("ordinary registration cannot certify dry postprocess");
   if(Guard.canSend("firstlight-scratch",a,-4,22))throw new AssertionError("pending admitted");
   committed.set(true);
   if(!Guard.canSend("firstlight-scratch",a,-4,22)||Guard.canSend("firstlight-scratch",b,-4,22)||Guard.canSend("firstlight-scratch",a,-3,22))throw new AssertionError("readiness/UUID");
  }
  if(Guard.canSend("firstlight-scratch",a,-4,22))throw new AssertionError("unregistered admitted");
  try(var reg=Guard.register("other-managed",b,(x,z)->{throw new IllegalStateException();})){if(Guard.canSend("other-managed",b,0,0)||Guard.readinessErrors()!=1)throw new AssertionError("exception fallback");}
  System.out.println("PASS scope/UUID/unregistered/readiness/error deny checks");
 }
}
