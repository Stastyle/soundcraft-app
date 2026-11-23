package com.touchless.studio.soundcraftf6220f;

import android.content.Context;
import android.media.*;
import android.net.Uri;
import android.os.Build;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

public class AudioEngine {
    public static final int RATE=ProjectModel.RATE;
    public interface Progress { void update(double seconds,boolean done); }
    public static class AudioData {
        public String file; public long frames;
        AudioData(String p,long n){file=p;frames=n;}
    }
    /** Digital output metering: post-EQ/post-track gain RMS and sample-peak in dBFS. */
    public static final class MeterLevel {
        public final float rms,peak;
        MeterLevel(float rms,float peak){
            this.rms=Math.max(0,rms);
            this.peak=Math.max(0,peak);
        }
        public float rmsDb(){return dbfs(rms);}
        public float peakDb(){return dbfs(peak);}
    }
    public static float dbfs(float linear){
        return linear<=0?Float.NEGATIVE_INFINITY:(float)(20*Math.log10(linear));
    }
    public static final class MeterSnapshot {
        private final Map<Integer,MeterLevel> tracks;
        public final MeterLevel master;
        public final boolean clippedBeforeLimiter;
        MeterSnapshot(Map<Integer,MeterLevel> levels,MeterLevel sum,boolean clipped){
            tracks=Collections.unmodifiableMap(new HashMap<>(levels));
            master=sum;
            clippedBeforeLimiter=clipped;
        }
        public MeterLevel track(int id){
            MeterLevel result=tracks.get(id);
            return result==null?new MeterLevel(0,0):result;
        }
    }
    private static final MeterSnapshot SILENT=
        new MeterSnapshot(Collections.emptyMap(),new MeterLevel(0,0),false);
    private volatile MeterSnapshot latestMeters=SILENT;
    public MeterSnapshot meters(){return latestMeters;}
    private static File newRaw(Context c) throws IOException {
        File dir=new File(c.getFilesDir(),"audio");
        if(!dir.exists()&&!dir.mkdirs())throw new IOException("Cannot create audio directory");
        return File.createTempFile("take_",".pcm",dir);
    }
    public static AudioData decode(Context ctx,Uri uri) throws Exception {
        File dest=newRaw(ctx);
        MediaExtractor extractor=new MediaExtractor();
        MediaCodec codec=null;
        boolean success=false;
        long frames=0;
        try {
            extractor.setDataSource(ctx,uri,null);
            int idx=-1;MediaFormat fmt=null;String mime=null;
            for(int i=0;i<extractor.getTrackCount();i++){
                MediaFormat f=extractor.getTrackFormat(i);
                String m=f.getString(MediaFormat.KEY_MIME);
                if(m!=null&&m.startsWith("audio/")){idx=i;fmt=f;mime=m;break;}
            }
            if(idx<0)throw new IOException("No audio stream found in this file");
            extractor.selectTrack(idx);
            codec=MediaCodec.createDecoderByType(mime);
            codec.configure(fmt,null,null,0);
            codec.start();
            int srcRate=fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)?fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE):RATE;
            int channels=fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)?fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT):1;
            int encoding=2; // PCM 16-bit, Android decoder default
            double step=srcRate/(double)RATE;
            long inputIndex=-1;double nextOut=0;float previous=0;
            boolean inDone=false,outDone=false;
            MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
            int idle=0;
            try(BufferedOutputStream stream=new BufferedOutputStream(new FileOutputStream(dest),65536)){
                while(!outDone){
                    if(!inDone){
                        int in=codec.dequeueInputBuffer(10000);
                        if(in>=0){
                            ByteBuffer buf=codec.getInputBuffer(in);
                            if(buf==null)throw new IOException("No decoder input buffer");
                            buf.clear();
                            int n=extractor.readSampleData(buf,0);
                            if(n<0){codec.queueInputBuffer(in,0,0,0,MediaCodec.BUFFER_FLAG_END_OF_STREAM);inDone=true;}
                            else{codec.queueInputBuffer(in,0,n,Math.max(0,extractor.getSampleTime()),0);extractor.advance();}
                        }
                    }
                    int out=codec.dequeueOutputBuffer(info,10000);
                    if(out==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){
                        MediaFormat of=codec.getOutputFormat();
                        if(of.containsKey(MediaFormat.KEY_SAMPLE_RATE))srcRate=of.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                        if(of.containsKey(MediaFormat.KEY_CHANNEL_COUNT))channels=of.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                        if(of.containsKey(MediaFormat.KEY_PCM_ENCODING))encoding=of.getInteger(MediaFormat.KEY_PCM_ENCODING);
                        step=srcRate/(double)RATE;
                    } else if(out>=0){
                        ByteBuffer buffer=codec.getOutputBuffer(out);
                        if(buffer!=null && info.size>0){
                            buffer.position(info.offset);
                            buffer.limit(info.offset+info.size);
                            buffer.order(ByteOrder.LITTLE_ENDIAN);
                            int stride=channels*(encoding==4?4:2);
                            int samples=info.size/Math.max(1,stride);
                            for(int i=0;i<samples;i++){
                                float v=0;
                                for(int c=0;c<channels;c++){
                                    v+=encoding==4?buffer.getFloat():buffer.getShort()/32768f;
                                }
                                v/=Math.max(1,channels);
                                inputIndex++;
                                if(inputIndex==0){
                                    previous=v;
                                    stream.write((int)(Math.max(-1,Math.min(1,v))*32767)&255);
                                    stream.write(((int)(Math.max(-1,Math.min(1,v))*32767)>>8)&255);
                                    frames++;nextOut=step;
                                } else {
                                    while(nextOut<=inputIndex+1e-8){
                                        double amount=nextOut-(inputIndex-1);
                                        float interpolated=previous+(v-previous)*(float)amount;
                                        int value=(int)(Math.max(-1,Math.min(1,interpolated))*32767);
                                        stream.write(value&255);stream.write((value>>8)&255);
                                        frames++;nextOut+=step;
                                    }
                                    previous=v;
                                }
                            }
                        }
                        outDone=(info.flags&MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0;
                        codec.releaseOutputBuffer(out,false);
                        idle=0;
                    }else if(++idle>300)throw new IOException("Audio decoder timed out");
                }
            }
            if(frames==0)throw new IOException("Audio file contained no decoded sound");
            success=true;
            return new AudioData(dest.getAbsolutePath(),frames);
        }finally{
            if(codec!=null){try{codec.stop();}catch(Exception ignored){}try{codec.release();}catch(Exception ignored){}}
            extractor.release();
            if(!success)dest.delete();
        }
    }

    public static float[] peaks(String path) {
        float[] levels=new float[320];
        try(RandomAccessFile f=new RandomAccessFile(path,"r")){
            long count=f.length()/2;
            for(int i=0;i<levels.length;i++){
                long start=count*i/levels.length, end=count*(i+1)/levels.length;
                long jump=Math.max(1,(end-start)/64);
                float max=.03f;
                double squared=0;
                int samples=0;
                for(long at=start;at<end;at+=jump){
                    f.seek(at*2);int lo=f.read();int hi=f.read();
                    if(lo<0||hi<0)break;
                    short sample=(short)(lo|(hi<<8));
                    float normalized=Math.abs(sample/32768f);
                    max=Math.max(max,normalized);
                    squared+=normalized*normalized;samples++;
                }
                // RMS adds body and musical variation; peaks preserve attacks.
                float rms=(float)Math.sqrt(squared/Math.max(1,samples));
                levels[i]=Math.min(1f,.8f*rms*1.9f+.2f*max);
            }
        }catch(Exception ignored){}
        return levels;
    }

    /**
     * Measured microphone PCM16 input telemetry. No simulated animation or FFT bins.
     * 1024-frame waveform windows coalesce dynamically, retaining the complete take
     * in bounded memory while the recording grows.
     */
    public static final class RecordingTelemetry {
        private final ArrayList<Float> peaks=new ArrayList<>();
        private long frames=0,binFrames=1024,partialFrames=0;
        private float partialPeak=0;
        private float rms=0,peak=0;
        private long clippedSamples=0;
        private float allTimePeak=0;
        public static final class Snapshot {
            public final long frames,clippedSamples;
            public final float rms,peak,highestPeak;
            public final float[] waveform;
            Snapshot(long frameCount,float rms,float peak,float highest,
                long clipped,float[] waveform){
                this.frames=frameCount;this.rms=rms;this.peak=peak;
                this.highestPeak=highest;this.clippedSamples=clipped;this.waveform=waveform;
            }
            public double elapsedSeconds(){return frames/(double)RATE;}
            public boolean clipped(){return clippedSamples>0;}
            public float peakDb(){return dbfs(peak);}
            public float rmsDb(){return dbfs(rms);}
        }
        /** Called on the AudioRecord worker, never on the main thread. */
        public synchronized void accept(short[] samples,int length){
            if(samples==null||length<0||length>samples.length)
                throw new IllegalArgumentException("Invalid PCM buffer");
            if(length==0)return;
            double energy=0;
            float windowPeak=0;
            long clipping=0;
            for(int i=0;i<length;i++){
                float normalized=Math.abs((int)samples[i])/32768f;
                energy+=normalized*normalized;
                windowPeak=Math.max(windowPeak,normalized);
                if(Math.abs((int)samples[i])>=32760)clipping++;
                partialPeak=Math.max(partialPeak,normalized);
                partialFrames++;
                if(partialFrames>=binFrames){
                    peaks.add(partialPeak);
                    partialPeak=0;
                    partialFrames=0;
                    if(peaks.size()>8192){
                        for(int k=0;k<4096;k++)
                            peaks.set(k,Math.max(peaks.get(k*2),peaks.get(k*2+1)));
                        peaks.subList(4096,peaks.size()).clear();
                        binFrames*=2;
                    }
                }
            }
            frames+=length;
            peak=windowPeak;
            rms=(float)Math.sqrt(energy/length);
            allTimePeak=Math.max(allTimePeak,windowPeak);
            clippedSamples+=clipping;
        }
        public synchronized Snapshot snapshot(){
            float[] levels=new float[peaks.size()+(partialFrames>0?1:0)];
            for(int i=0;i<peaks.size();i++)levels[i]=peaks.get(i);
            if(partialFrames>0)levels[levels.length-1]=partialPeak;
            return new Snapshot(frames,rms,peak,allTimePeak,clippedSamples,levels);
        }
    }
    public static class Recorder {
        private final AudioRecord recorder;
        private final File file;
        private final RecordingTelemetry telemetry=new RecordingTelemetry();
        private Thread worker;
        private final AtomicBoolean running=new AtomicBoolean(false);
        private volatile Exception error;
        Recorder(Context c) throws Exception {
            file=newRaw(c);
            int min=AudioRecord.getMinBufferSize(RATE,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
            if(min<0)throw new IOException("Microphone not available");
            recorder=new AudioRecord(MediaRecorder.AudioSource.MIC,RATE,AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,Math.max(min*2,8192));
            if(recorder.getState()!=AudioRecord.STATE_INITIALIZED)throw new IOException("Could not initialize microphone");
        }
        public void start() throws Exception {
            recorder.startRecording();
            if(recorder.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)
                throw new IOException("Microphone cannot start");
            running.set(true);
            worker=new Thread(()->{
                short[] samples=new short[2048];
                byte[] raw=new byte[4096];
                try(BufferedOutputStream stream=new BufferedOutputStream(new FileOutputStream(file))){
                    while(running.get()){
                        int n=recorder.read(samples,0,samples.length);
                        if(n<0)throw new IOException("Microphone error "+n);
                        if(n==0)continue;
                        for(int i=0;i<n;i++){
                            raw[2*i]=(byte)samples[i];
                            raw[2*i+1]=(byte)(samples[i]>>8);
                        }
                        stream.write(raw,0,n*2);
                        // Update the visual progress only AFTER the samples were accepted.
                        telemetry.accept(samples,n);
                    }
                }catch(Exception ex){error=ex;}
                finally{running.set(false);}
            },"SoundCraft recorder");
            worker.start();
        }
        public AudioData stop() throws Exception {
            running.set(false);
            try{recorder.stop();}catch(Exception ignored){}
            if(worker!=null)worker.join(2500);
            recorder.release();
            if(worker!=null&&worker.isAlive())
                throw new IOException("Recording worker did not finish writing");
            if(error!=null)throw error;
            long frames=file.length()/2;
            if(frames==0)throw new IOException("Nothing was recorded");
            return new AudioData(file.getAbsolutePath(),frames);
        }
        public long elapsedFrames(){return telemetry.snapshot().frames;}
        public RecordingTelemetry.Snapshot snapshot(){return telemetry.snapshot();}
        public Exception error(){return error;}
    }

    private static class Biquad {
        double b0,b1,b2,a1,a2,z1=0,z2=0;
        Biquad(double hz,double gain){
            double A=Math.pow(10,gain/40.0),w=2*Math.PI*hz/RATE;
            double alpha=Math.sin(w)/(2*1.4),cs=Math.cos(w);
            double a0=1+alpha/A;
            b0=(1+alpha*A)/a0;b1=(-2*cs)/a0;b2=(1-alpha*A)/a0;
            a1=(-2*cs)/a0;a2=(1-alpha/A)/a0;
        }
        float next(float x){
            double out=b0*x+z1;
            z1=b1*x-a1*out+z2;
            z2=b2*x-a2*out;
            return (float)out;
        }
    }

    public static class RenderSession implements Closeable {
        private final ProjectModel project;
        private final Map<String,RandomAccessFile> sources=new HashMap<>();
        private final Map<Integer,ArrayList<Biquad>> processors=new HashMap<>();
        private volatile MeterSnapshot lastMeters=SILENT;
        public MeterSnapshot meters(){return lastMeters;}
        private final double[] freqs={31,62,125,250,500,1000,2000,4000,8000,16000};
        public RenderSession(ProjectModel p){
            project=p;
            for(ProjectModel.Track t:p.tracks){
                ArrayList<Biquad> bs=new ArrayList<>();
                for(int i=0;i<10;i++)if(Math.abs(t.eq[i])>.03f)bs.add(new Biquad(freqs[i],t.eq[i]));
                processors.put(t.id,bs);
            }
        }
        public byte[] render(long frame,int n) throws IOException {
            float[] mix=new float[n];
            Map<Integer,MeterLevel> channelLevels=new HashMap<>();
            boolean anySolo=false;
            for(ProjectModel.Track candidate:project.tracks)if(candidate.solo){anySolo=true;break;}
            for(ProjectModel.Track t:project.tracks){
                if(t.mute || (anySolo && !t.solo) || t.volume<=0)continue;
                float[] signal=new float[n];
                for(ProjectModel.Clip c:t.clips){
                    long clipStart=Math.round(c.start*RATE);
                    long clipEnd=clipStart+(c.outFrame-c.inFrame);
                    long overlapStart=Math.max(frame,clipStart);
                    long overlapEnd=Math.min(frame+n,clipEnd);
                    if(overlapEnd<=overlapStart)continue;
                    RandomAccessFile f=sources.get(c.file);
                    if(f==null){f=new RandomAccessFile(c.file,"r");sources.put(c.file,f);}
                    long sourceStart=c.inFrame+overlapStart-clipStart;
                    int count=(int)(overlapEnd-overlapStart);
                    byte[] data=new byte[count*2];
                    f.seek(sourceStart*2);
                    int read=f.read(data);
                    if(read<=0)continue;
                    for(int k=0;k<read/2;k++){
                        short value=(short)((data[2*k]&255)|((data[2*k+1]&255)<<8));
                        long rel=overlapStart+k-clipStart;
                        double gain=1;
                        double length=c.outFrame-c.inFrame;
                        if(c.fadeIn>0)gain=Math.min(gain,rel/(c.fadeIn*RATE));
                        if(c.fadeOut>0)gain=Math.min(gain,(length-rel)/(c.fadeOut*RATE));
                        gain=Math.max(0,Math.min(1,gain));
                        signal[(int)(overlapStart-frame)+k]+=value/32768f*(float)gain;
                    }
                }
                ArrayList<Biquad> eq=processors.get(t.id);
                double sumSquares=0;
                float channelPeak=0;
                for(int i=0;i<n;i++){
                    float v=signal[i];
                    for(Biquad b:eq)v=b.next(v);
                    v*=t.volume;
                    channelPeak=Math.max(channelPeak,Math.abs(v));
                    sumSquares+=v*v;
                    mix[i]+=v;
                }
                channelLevels.put(t.id,new MeterLevel(
                    (float)Math.sqrt(sumSquares/Math.max(1,n)),channelPeak));
            }
            byte[] bytes=new byte[n*2];
            double masterSquareSum=0;
            float masterPeak=0;
            boolean clipped=false;
            for(int i=0;i<n;i++){
                float x=mix[i];
                if(Math.abs(x)>1f)clipped=true;
                // Smooth limiter avoids hard digital clipping on summed tracks.
                if(x>1||x< -1)x=(float)Math.tanh(x);
                x=Math.max(-1,Math.min(1,x));
                masterSquareSum+=x*x;
                masterPeak=Math.max(masterPeak,Math.abs(x));
                short v=(short)Math.round(x*32767);
                bytes[2*i]=(byte)v;bytes[2*i+1]=(byte)(v>>8);
            }
            lastMeters=new MeterSnapshot(channelLevels,new MeterLevel(
                (float)Math.sqrt(masterSquareSum/Math.max(1,n)),masterPeak),clipped);
            return bytes;
        }
        @Override public void close(){
            for(RandomAccessFile f:sources.values())try{f.close();}catch(Exception ignored){}
            sources.clear();
        }
    }

    private volatile boolean playing=false;
    private volatile long seekRequest=-1;
    private volatile long playbackSerial=0;
    private Thread playbackThread;
    public boolean isPlaying(){return playing;}
    public void seek(double seconds){
        if(playing)seekRequest=Math.max(0,Math.round(seconds*RATE));
    }
    public void restartLoop(ProjectModel project){
        if(playing && project.hasValidLoop())seek(project.loopStart);
    }
    public synchronized void stopPlayback(){
        latestMeters=SILENT;
        playing=false;
        playbackSerial++;
        if(playbackThread!=null)playbackThread.interrupt();
    }
    public synchronized void play(ProjectModel project,double from,Progress callback){
        stopPlayback();
        playing=true;
        final long serial=playbackSerial;
        final long start=Math.max(0,Math.round(from*RATE));
        seekRequest=-1;
        playbackThread=new Thread(()->{
            AudioTrack track=null;
            RenderSession engine=null;
            try{
                int min=AudioTrack.getMinBufferSize(RATE,AudioFormat.CHANNEL_OUT_MONO,AudioFormat.ENCODING_PCM_16BIT);
                if(min<0)throw new IOException("Audio playback unavailable");
                track=new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                    .setAudioFormat(new AudioFormat.Builder().setSampleRate(RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                    .setBufferSizeInBytes(Math.max(min,8192)).setTransferMode(AudioTrack.MODE_STREAM).build();
                engine=new RenderSession(project);
                track.play();
                long current=start;
                int iter=0;
                while(playing && playbackSerial==serial && !Thread.currentThread().isInterrupted()){
                    long request=seekRequest;
                    if(request>=0){
                        seekRequest=-1;current=request;
                        track.pause();track.flush();track.play();
                        engine.close();engine=new RenderSession(project);
                        callback.update(current/(double)RATE,false);
                    }
                    long duration=Math.max(0,(long)Math.ceil(project.duration()*RATE));
                    boolean loop=project.hasValidLoop();
                    long loopStart=Math.max(0,(long)Math.round(project.loopStart*RATE));
                    long loopEnd=Math.min(duration,(long)Math.round(project.loopEnd*RATE));
                    if(loopEnd-loopStart<128)loop=false;
                    long boundary=loop?loopEnd:duration;
                    if(loop && (current<loopStart || current>=loopEnd)){
                        current=loopStart;
                        track.pause();track.flush();track.play();
                        engine.close();engine=new RenderSession(project);
                        callback.update(current/(double)RATE,false);
                    }
                    if(current>=boundary){
                        if(loop)continue;
                        break;
                    }
                    int n=(int)Math.min(1024,boundary-current);
                    if(n<=0)break;
                    byte[] pcm=engine.render(current,n);
                    latestMeters=engine.meters();
                    int written=0;
                    while(written<pcm.length && playing && playbackSerial==serial && seekRequest<0){
                        int w=track.write(pcm,written,pcm.length-written,AudioTrack.WRITE_BLOCKING);
                        if(w<=0)throw new IOException("Audio output failed: "+w);
                        written+=w;
                    }
                    if(seekRequest>=0)continue;
                    current+=n;
                    if(iter++%3==0)callback.update(current/(double)RATE,false);
                }
                if(playing && playbackSerial==serial)callback.update(current/(double)RATE,true);
            }catch(Exception ex){
                if(playing&&playbackSerial==serial)callback.update(-1,true);
            }finally{
                if(playbackSerial==serial)latestMeters=SILENT;
                if(engine!=null)engine.close();
                if(track!=null)try{track.pause();track.flush();track.release();}catch(Exception ignored){}
                if(playbackSerial==serial)playing=false;
            }
        },"SoundCraft playback");
        playbackThread.start();
    }
    private static void le16(DataOutputStream d,int n)throws IOException {d.writeByte(n&255);d.writeByte((n>>>8)&255);}
    private static void le32(DataOutputStream d,long n)throws IOException {for(int i=0;i<4;i++)d.writeByte((int)(n>>>(8*i))&255);}
    private static void ascii(DataOutputStream d,String s)throws IOException{d.write(s.getBytes("US-ASCII"));}
    private static void exportWav(ProjectModel p,File f)throws Exception{
        long total=Math.max(1,(long)Math.ceil(p.duration()*RATE));
        long data=total*2;
        if(data>0xFFFFFF00L)throw new IOException("Session is too long for WAV");
        try(DataOutputStream d=new DataOutputStream(new BufferedOutputStream(new FileOutputStream(f)));
            RenderSession r=new RenderSession(p)){
            ascii(d,"RIFF");le32(d,36+data);ascii(d,"WAVEfmt ");
            le32(d,16);le16(d,1);le16(d,1);le32(d,RATE);le32(d,RATE*2);le16(d,2);le16(d,16);
            ascii(d,"data");le32(d,data);
            for(long at=0;at<total;){
                int n=(int)Math.min(4096,total-at);d.write(r.render(at,n));at+=n;
            }
        }
    }
    private static void exportAiff(ProjectModel p,File f)throws Exception{
        long total=Math.max(1,(long)Math.ceil(p.duration()*RATE));
        long data=total*2;
        if(data>0xFFFFFF00L)throw new IOException("Session is too long for AIFF");
        try(DataOutputStream d=new DataOutputStream(new BufferedOutputStream(new FileOutputStream(f)));
            RenderSession r=new RenderSession(p)){
            ascii(d,"FORM");d.writeInt((int)(46+data));ascii(d,"AIFF");
            ascii(d,"COMM");d.writeInt(18);d.writeShort(1);d.writeInt((int)total);d.writeShort(16);
            d.write(new byte[]{(byte)0x40,(byte)0x0e,(byte)0xac,(byte)0x44,0,0,0,0,0,0});
            ascii(d,"SSND");d.writeInt((int)(8+data));d.writeInt(0);d.writeInt(0);
            for(long at=0;at<total;){
                int n=(int)Math.min(4096,total-at);byte[] pcm=r.render(at,n);
                for(int k=0;k<pcm.length;k+=2){d.writeByte(pcm[k+1]);d.writeByte(pcm[k]);}
                at+=n;
            }
        }
    }
    private static void exportAac(ProjectModel p,File file)throws Exception{
        MediaCodec encoder=null;
        MediaMuxer muxer=null;
        boolean started=false;
        try(RenderSession r=new RenderSession(p)){
            MediaFormat fmt=MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC,RATE,1);
            fmt.setInteger(MediaFormat.KEY_AAC_PROFILE,MediaCodecInfo.CodecProfileLevel.AACObjectLC);
            fmt.setInteger(MediaFormat.KEY_BIT_RATE,192000);
            fmt.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE,8192);
            encoder=MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
            encoder.configure(fmt,null,null,MediaCodec.CONFIGURE_FLAG_ENCODE);encoder.start();
            muxer=new MediaMuxer(file.getAbsolutePath(),MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            long total=Math.max(1,(long)Math.ceil(p.duration()*RATE)),pos=0;
            boolean inputEos=false,outputEos=false;
            int track=-1,stall=0;
            MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
            while(!outputEos){
                if(!inputEos){
                    int id=encoder.dequeueInputBuffer(10000);
                    if(id>=0){
                        ByteBuffer input=encoder.getInputBuffer(id);
                        if(input==null)throw new IOException("No encoder input buffer");
                        input.clear();
                        if(pos>=total){
                            encoder.queueInputBuffer(id,0,0,pos*1000000/RATE,MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inputEos=true;
                        }else{
                            int n=(int)Math.min(Math.min(total-pos,2048),input.capacity()/2);
                            if(n<=0)throw new IOException("Encoder input too small");
                            byte[] pcm=r.render(pos,n);
                            input.put(pcm);
                            encoder.queueInputBuffer(id,0,pcm.length,pos*1000000/RATE,0);
                            pos+=n;
                        }
                    }
                }
                int out=encoder.dequeueOutputBuffer(info,10000);
                if(out==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){
                    if(started)throw new IOException("Unexpected encoder format change");
                    track=muxer.addTrack(encoder.getOutputFormat());
                    muxer.start();started=true;
                } else if(out>=0){
                    ByteBuffer output=encoder.getOutputBuffer(out);
                    if(output!=null&&info.size>0&&(info.flags&MediaCodec.BUFFER_FLAG_CODEC_CONFIG)==0){
                        if(!started)throw new IOException("AAC muxer not started");
                        output.position(info.offset);output.limit(info.offset+info.size);
                        muxer.writeSampleData(track,output,info);
                    }
                    outputEos=(info.flags&MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0;
                    encoder.releaseOutputBuffer(out,false);
                    stall=0;
                }else if(++stall>500)throw new IOException("AAC encoder timed out");
            }
        }finally{
            if(encoder!=null){try{encoder.stop();}catch(Exception ignored){}try{encoder.release();}catch(Exception ignored){}}
            if(muxer!=null){if(started)try{muxer.stop();}catch(Exception ignored){}try{muxer.release();}catch(Exception ignored){}}
        }
    }
    public static File export(Context context,ProjectModel project,String format)throws Exception{
        File dir=context.getExternalFilesDir(android.os.Environment.DIRECTORY_MUSIC);
        if(dir==null)dir=context.getFilesDir();
        dir=new File(dir,"SoundCraft");
        if(!dir.exists()&&!dir.mkdirs())throw new IOException("Cannot create export folder");
        String ext=format.equals("M4A")?"m4a":format.equals("AIFF")?"aiff":"wav";
        File out=new File(dir,"SoundCraft_"+System.currentTimeMillis()+"."+ext);
        try{
            if(format.equals("M4A"))exportAac(project,out);
            else if(format.equals("AIFF"))exportAiff(project,out);
            else exportWav(project,out);
            return out;
        }catch(Exception e){out.delete();throw e;}
    }
}