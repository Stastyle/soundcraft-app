package com.touchless.studio.soundcraftf6220f;

import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;

/** Existing editor regression tests enter through the new project landing page. */
public final class ProjectTestUi {
    private ProjectTestUi(){}
    public static View withTag(View root,String tag){
        if(root==null)return null;
        if(tag.equals(root.getTag()))return root;
        if(root instanceof ViewGroup){
            ViewGroup group=(ViewGroup)root;
            for(int i=0;i<group.getChildCount();i++){
                View found=withTag(group.getChildAt(i),tag);
                if(found!=null)return found;
            }
        }
        return null;
    }
    public static View described(View root,String description){
        if(root==null)return null;
        if(root.getContentDescription()!=null &&
            description.equals(root.getContentDescription().toString()))return root;
        if(root instanceof ViewGroup){
            ViewGroup group=(ViewGroup)root;
            for(int i=0;i<group.getChildCount();i++){
                View found=described(group.getChildAt(i),description);
                if(found!=null)return found;
            }
        }
        return null;
    }
    public static MainActivity launchEditor(){
        MainActivity activity=(MainActivity)StudioTest.launchMain();
        String current=ProjectModel.load(StudioTest.context()).projectId;
        StudioTest.waitFor(()->withTag(activity.getWindow().getDecorView(),current)!=null,2400);
        View project=withTag(activity.getWindow().getDecorView(),current);
        if(project==null)throw new AssertionError("Current project not visible in landing page");
        StudioTest.click(project);
        StudioTest.waitFor(()->{
            View play=described(activity.getWindow().getDecorView(),"Play project");
            return play!=null&&play.isShown();
        },2400);
        return activity;
    }
}