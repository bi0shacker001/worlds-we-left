package com.oniimediaworks.wwlboundary;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.nio.ByteBuffer;

/** Same endpoint-preserving organic apron scalar as the source-bound Python terrain
 * planner. Seeded low-frequency lattice noise, no per-chunk RNG or hard empty strip.
 * Density values are authored-policy multipliers, not exact native feature rates.
 */
public final class OrganicApronPolicy{
    private OrganicApronPolicy(){}
    public record Limits(int densityPermille,int maxHeight,int maxRadius){}
    private static double smooth(double t){return t*t*(3-2*t);}
    private static double unit(long seed,int x,int z){
        // Exact canonical compact JSON array used in existing Python feature_plan.sha.
        String json="["+seed+",\"apron-value-noise-v1\","+x+","+z+"]";
        try{
            long bits=ByteBuffer.wrap(MessageDigest.getInstance("SHA-256").digest(json.getBytes(StandardCharsets.UTF_8))).getLong();
            // unsigned high 53 bits, same probability to double precision.
            return (bits>>>11)*0x1.0p-53;
        }catch(java.security.NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }
    public static double weight(long seed,int x,int z,double distance,int width){
        if(!Double.isFinite(distance)||width<=0)throw new IllegalArgumentException("invalid apron distance/width");
        if(distance<=0)return 0;if(distance>=width)return 1;
        int period=12,ix=Math.floorDiv(x,period),iz=Math.floorDiv(z,period);
        double fx=smooth(Math.floorMod(x,period)/(double)period),fz=smooth(Math.floorMod(z,period)/(double)period);
        double a=(2*unit(seed,ix,iz)-1)*(1-fx)+(2*unit(seed,ix+1,iz)-1)*fx;
        double b=(2*unit(seed,ix,iz+1)-1)*(1-fx)+(2*unit(seed,ix+1,iz+1)-1)*fx;
        double t=distance/width,w=Math.max(0,Math.min(1,t+0.12*(a*(1-fz)+b*fz)*Math.sin(Math.PI*t)));
        return smooth(w);
    }
    public static Limits limits(long seed,int x,int z,double distance,int width,boolean large){
        double w=weight(seed,x,z,distance,width),floor=large?.24:.58;
        return new Limits((int)Math.round(1000*(floor+(1-floor)*w)),4+(int)Math.floor(16*w),2+(int)Math.floor(8*w));
    }
}
