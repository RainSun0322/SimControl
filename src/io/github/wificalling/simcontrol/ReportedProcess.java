package io.github.wificalling.simcontrol;
/** Partial status reports carry no process lifecycle information. */
final class ReportedProcess {
 private int pid=-1;
 boolean update(Integer reportedPid){
  if(reportedPid==null)return false;
  if(reportedPid<=0)throw new IllegalArgumentException("进程 ID 无效");
  if(pid==reportedPid)return false;
  pid=reportedPid;return true;
 }
}
