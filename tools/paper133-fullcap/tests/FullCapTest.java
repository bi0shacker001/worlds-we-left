import wwl.fullcap.FullCapBridge;
public final class FullCapTest{
 public static void main(String[] args){
  for(String s:new String[]{"INACCESSIBLE","FULL","BLOCK_TICKING","ENTITY_TICKING"}){
   same(s,FullCapBridge.capName(s,false,false));same(s,FullCapBridge.capName(s,true,true));
  }
  same("INACCESSIBLE",FullCapBridge.capName("INACCESSIBLE",true,false));same("FULL",FullCapBridge.capName("FULL",true,false));
  same("FULL",FullCapBridge.capName("BLOCK_TICKING",true,false));same("FULL",FullCapBridge.capName("ENTITY_TICKING",true,false));
  try{FullCapBridge.capName("UNKNOWN",true,false);throw new AssertionError();}catch(IllegalArgumentException good){}
  if(FullCapBridge.key(-1,-2)==FullCapBridge.key(-2,-1))throw new AssertionError();
  System.out.println("Full status cap preserves unload/unmanaged/receipt, blocks premature block+entity ticking.");
 }
 static void same(String a,String b){if(!a.equals(b))throw new AssertionError(a+" != "+b);}
}
