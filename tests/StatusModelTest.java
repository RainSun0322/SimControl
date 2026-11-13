package io.github.wificalling.simcontrol;
import java.util.*;
public final class StatusModelTest {
 public static void main(String[] args){
  List<CellStatus.Record> lte=Arrays.asList(new CellStatus.Record(1,1,5,13,3),new CellStatus.Record(2,1,5,13,3));CellStatus a=new CellStatus(1,lte,false);assert a.registration.equals("已注册")&&a.technology.equals("LTE")&&a.roaming.equals("国际漫游");
  List<CellStatus.Record> wifi=Arrays.asList(new CellStatus.Record(2,2,1,18,0),new CellStatus.Record(2,1,1,18,0));a=new CellStatus(0,wifi,false);assert a.registration.equals("无线电已关闭");a=new CellStatus(1,wifi,false);assert a.registration.equals("未注册")&&a.technology.equals("—");a=new CellStatus(0,lte,false);assert !a.conflict.isEmpty();a=new CellStatus(-1,lte,false);assert a.registration.equals("未读取");a=new CellStatus(1,Arrays.asList(new CellStatus.Record(2,1,2,0,0)),false);assert a.registration.equals("搜索中");
  assert StatusComparison.radio(true,false,true,1,true,false).equals("已生效");assert StatusComparison.radio(true,false,false,1,true,false).equals("不一致");assert StatusComparison.radio(true,true,true,0,true,false).equals("已生效");assert StatusComparison.radio(true,false,false,-1,false,false).equals("未读取");assert StatusComparison.radio(true,false,false,1,true,true).equals("处理中");
  assert StatusComparison.wfc(true,false,true,true,false,false,true,false,true,false).equals("等待条件");assert StatusComparison.wfc(true,false,true,false,false,false,false,false,true,false).equals("已生效");assert StatusComparison.wfc(true,false,true,true,true,true,false,false,true,false).equals("已生效");assert StatusComparison.wfc(true,true,true,true,false,false,false,false,true,false).equals("已生效");assert StatusComparison.wfc(true,false,true,true,false,false,true,true,false,false).equals("未读取");
  System.out.println("PASS: typed LTE roaming/IWLAN exclusion, stale records, radio targets, airplane overrides, manual close, protection, missing and transitioning states");
 }
}
