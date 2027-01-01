package org.bloodlang.ui;
import java.nio.file.*; import java.util.*;
final class Replay { public static void main(String[] a) throws Exception {
 long P=Math.round(1e9/Double.parseDouble(a[1])); Map<String,int[]> n=new TreeMap<>(); String run=""; FrameBacklog b=null; long w=-1;
 for (String l: Files.readAllLines(Path.of(a[0])).subList(1,Files.readAllLines(Path.of(a[0])).size())) { String[] f=l.split(",");
  if (f[1].equals("0")||f[8].isEmpty()||f[8].equals("0")) continue; String k=f[0]+f[1]; if(!k.equals(run)){run=k;b=new FrameBacklog();w=-1;}
  long v=Long.parseLong(f[2]),s=Long.parseLong(f[3]),d=Long.parseLong(f[8]); int depth=(int)Math.round((d-v)/(double)P);
  if(b.skip(v,s,w,P)) n.computeIfAbsent(f[0],x->new int[2])[depth>=4?0:1]++;
  w=0; for(int i=9;i<14;i++) w+=Long.parseLong(f[i])*1000; }
 n.forEach((k,c)->System.out.print(k+" right "+c[0]+" wrong "+c[1]+"; ")); System.out.println(); } }
