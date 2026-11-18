package com.touchless.studio.soundcraftf6220f;

import java.io.*;
import java.util.*;

public final class BeatDetector {
    public static class Result {
        public final double bpm,offset,confidence;
        Result(double b,double o,double c){bpm=b;offset=o;confidence=c;}
    }
    /**
     * Estimates tempo from repeated transients in the selected clip (up to 90 s).
     * The returned phase is in project time, so all tracks share the same grid.
     */
    public static Result detect(ProjectModel.Clip clip)throws IOException{
        if(clip==null)throw new IOException("Select a clip with audible beats first");
        final int hop=441;
        long usable=Math.min(clip.outFrame-clip.inFrame,ProjectModel.RATE*90L);
        int n=(int)(usable/hop);
        if(n<300)throw new IOException("Use at least 3 seconds of audio");
        double[] power=new double[n];
        try(RandomAccessFile f=new RandomAccessFile(clip.file,"r")){
            f.seek(clip.inFrame*2);
            byte[] buf=new byte[hop*2];
            for(int i=0;i<n;i++){
                f.readFully(buf);
                double sum=0;
                for(int j=0;j<hop;j++){
                    int value=(short)((buf[2*j]&255)|((buf[2*j+1]&255)<<8));
                    double v=value/32768.0;
                    sum+=v*v;
                }
                power[i]=Math.sqrt(sum/hop);
            }
        }
        // Log energy and positive changes suppress sustained tones and foreground clicks.
        double[] onsets=new double[n];
        double avg=0;
        for(int i=1;i<n;i++){
            double now=Math.log(1e-5+power[i]),prev=Math.log(1e-5+power[i-1]);
            double diff=Math.max(0,now-prev);
            avg=.95*avg+.05*diff;
            onsets[i]=Math.max(0,diff-avg*1.15);
        }
        // Reject almost-silent or unstructured material.
        double total=0,sumSq=0;for(double d:onsets){total+=d;sumSq+=d*d;}
        if(total<0.3||sumSq<.05)throw new IOException("Not enough rhythmic transients");
        double best=-1,second=-1;int bestLag=0;
        int minLag=(int)Math.round(6000.0/210),maxLag=(int)Math.round(6000.0/55);
        // autocorrelation of onset strength with partial-time weighting
        for(int lag=minLag;lag<=maxLag;lag++){
            double score=0,a=0,b=0;
            for(int i=lag;i<n;i++){
                score+=onsets[i]*onsets[i-lag];
                a+=onsets[i]*onsets[i];b+=onsets[i-lag]*onsets[i-lag];
            }
            score=score/Math.sqrt(a*b+1e-8);
            // slightly penalize implausibly quick metronomes
            double bpm=6000.0/lag;
            if(bpm>180)score*=.93;
            if(score>best){second=best;best=score;bestLag=lag;}
            else if(score>second)second=score;
        }
        if(bestLag==0||best<.07)throw new IOException("Tempo is not clear enough to detect");
        // Permit more conventional metronome tempos when half/double are equally credible.
        int alternative=bestLag*2;
        if(alternative<=maxLag){
            double score=0,a=0,b=0;
            for(int i=alternative;i<n;i++){
                score+=onsets[i]*onsets[i-alternative];
                a+=onsets[i]*onsets[i];b+=onsets[i-alternative]*onsets[i-alternative];
            }
            if(score/Math.sqrt(a*b+1e-8)>=best*.92 && 6000.0/bestLag>150)bestLag=alternative;
        }
        // Determine beat phase using a rolling weighted histogram of onset strength.
        double[] phase=new double[bestLag];
        for(int i=0;i<n;i++){
            for(int off=-2;off<=2;off++){
                int bin=(i+off+bestLag*10)%bestLag;
                phase[bin]+=onsets[i]*Math.exp(-off*off/2.0);
            }
        }
        int phaseBin=0;
        for(int i=1;i<phase.length;i++)if(phase[i]>phase[phaseBin])phaseBin=i;
        double bpm=6000.0/bestLag;
        double offset=(clip.start+(phaseBin*.01));
        double period=60.0/bpm;
        offset=((offset%period)+period)%period;
        return new Result(bpm,offset,best);
    }
}