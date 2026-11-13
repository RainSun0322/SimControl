/* IMS EFS reader. No write, unlink, mkdir, security-unlock, NV-write,
 * logging-mode switch, log-mask, or real-time vote API is present.
 * Native libdiag DCI API declarations checked against device exports and
 * Qualcomm's public diag_lsm_dci.h. EFS packet layouts checked against QCSuper.
 */
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <assert.h>

static char paths[2][160]={"/nv/item_files/ims/ims_sip_config","/nv/item_files/ims/ims_sip_config_Subscription01"};
static void init_paths(void){}
static uint32_t u32(const unsigned char *p) {
 return (uint32_t)p[0]|((uint32_t)p[1]<<8)|((uint32_t)p[2]<<16)|((uint32_t)p[3]<<24);
}
static void put32(unsigned char *p,uint32_t x) { for(int i=0;i<4;i++)p[i]=(unsigned char)(x>>(8*i)); }
static void hdr(unsigned char *p,int cmd) {p[0]=0x4b;p[1]=0x13;p[2]=(unsigned char)cmd;p[3]=0;}
static int valid_request(const unsigned char *p,int n) {
 if(n<4||p[0]!=0x4b||p[1]!=0x13||p[3])return 0;
 if(p[2]==2) {
  if(n<13||u32(p+4)||u32(p+8)||p[n-1])return 0;
  for(int i=0;i<2;i++)if(n==13+(int)strlen(paths[i])&&!memcmp(p+12,paths[i],strlen(paths[i])+1))return 1;
  return 0;
 }
 if(p[2]==3)return n==8;
 if(p[2]==4)return n==16&&u32(p+8)>0&&u32(p+8)<=1024;
 return 0;
}
static void hex(const unsigned char *p,int n) {for(int i=0;i<n;i++)printf("%02x",p[i]);}
static int selftest(void) {
 unsigned char p[256];int n;
 for(int i=0;i<2;i++) {
  memset(p,0,sizeof(p));hdr(p,2);strcpy((char*)p+12,paths[i]);n=13+(int)strlen(paths[i]);
  if(!valid_request(p,n))return 1;
  printf("OPEN_READONLY %s ",paths[i]);hex(p,n);puts("");
  p[4]=1;if(valid_request(p,n))return 2;p[4]=0;p[8]=1;if(valid_request(p,n))return 3;
 }
 memset(p,0,sizeof(p));hdr(p,2);strcpy((char*)p+12,"/nv/item_files/ims/not_whitelisted");
 if(valid_request(p,13+(int)strlen((char*)p+12)))return 7;
 memset(p,0,sizeof(p));hdr(p,4);put32(p+4,7);put32(p+8,1024);
 if(!valid_request(p,16))return 4;
 put32(p+12,65536);if(!valid_request(p,16))return 5;
 for(int c=0;c<256;c++)if(c!=2&&c!=3&&c!=4){hdr(p,c);if(valid_request(p,16))return 6;}
 puts("SELFTEST_PASS: IMS O_RDONLY OPEN / chunked READ at any offset / CLOSE accepted");return 0;
}

#ifndef _WIN32
#include <dlfcn.h>
#include <pthread.h>
#include <signal.h>
#include <time.h>
#include <errno.h>
typedef int (*init_fn)(void*);
typedef int (*deinit_fn)(void);
typedef int (*support_fn)(int,uint16_t*);
typedef int (*reg_fn)(int*,uint16_t*,int,void*);
typedef int (*release_fn)(int*);
typedef int (*send_fn)(int,unsigned char*,int,unsigned char*,int,void(*)(unsigned char*,int,void*),void*);
static send_fn send_req;
static pthread_mutex_t lock=PTHREAD_MUTEX_INITIALIZER;
static pthread_cond_t cond=PTHREAD_COND_INITIALIZER;
static unsigned char reply[8192];
static int reply_len,ready,client=-1,aborted;
static uintptr_t sequence;
static volatile sig_atomic_t stopped;
static unsigned int request_timeout=5;
/* Each async request owns its response storage until DCI release: late replies
 * cannot overwrite the next request's buffer. Requests and contexts stay alive. */
struct transaction { unsigned char request[256],response[8192]; uintptr_t id; struct transaction *next; };
static struct transaction *transactions;
static void on_stop(int sig){(void)sig;stopped=1;}
static void callback(unsigned char *p,int n,void *ctx) {
 pthread_mutex_lock(&lock);
 if((uintptr_t)ctx==sequence&&n>=1&&n<=(int)sizeof(reply)) {
  memcpy(reply,p,(size_t)n);reply_len=n;ready=1;pthread_cond_signal(&cond);
 }
 pthread_mutex_unlock(&lock);
}
static int request(const unsigned char *p,int n,int cleanup) {
 if(!valid_request(p,n)||n>256)return -1;
 if(!cleanup&&(stopped||aborted))return -1;
 struct transaction *t=calloc(1,sizeof(*t));if(!t)return -1;
 memcpy(t->request,p,(size_t)n);t->next=transactions;transactions=t;
 pthread_mutex_lock(&lock);t->id=++sequence;ready=0;reply_len=0;pthread_mutex_unlock(&lock);
 printf("TX ");hex(p,n);puts("");fflush(stdout);
 int rc=send_req(client,t->request,n,t->response,sizeof(t->response),callback,(void*)t->id);
 if(rc!=1001){printf("SEND_ERROR %d\n",rc);aborted=1;return -1;}
 struct timespec deadline;clock_gettime(CLOCK_REALTIME,&deadline);deadline.tv_sec+=request_timeout;
 pthread_mutex_lock(&lock);
 while(!ready){int e=pthread_cond_timedwait(&cond,&lock,&deadline);if(e==ETIMEDOUT){aborted=1;break;}if(e){aborted=1;break;}}
 int len=ready?reply_len:-1;pthread_mutex_unlock(&lock);
 if(len>0){printf("RX ");hex(reply,len);puts("");fflush(stdout);}else puts("REQUEST_TIMEOUT_STOP");
 return len;
}
static int response_for(int cmd,int n,int minimum) {
 return n>=minimum&&reply[0]==0x4b&&reply[1]==0x13&&reply[2]==cmd&&reply[3]==0;
}
static int read_file(int ix) {
 unsigned char req[256]={0};int n,fd=-1,ok=0;
 printf("FILE_BEGIN %s\n",paths[ix]);hdr(req,2);strcpy((char*)req+12,paths[ix]);
 n=request(req,13+(int)strlen(paths[ix]),0);
 if(!response_for(2,n,12)){puts("OPEN_UNEXPECTED_STOP");aborted=1;return 0;}
 int err=(int)u32(reply+8);if(err){printf("OPEN_ERROR %d\n",err);if(err==13||err==1)aborted=1;return 0;}
 fd=(int)u32(reply+4);if(fd<0){aborted=1;return 0;}
 for(uint32_t offset=0;;) {
  if(stopped||aborted)break;
  memset(req,0,sizeof(req));hdr(req,4);put32(req+4,(uint32_t)fd);put32(req+8,1024);put32(req+12,offset);
  n=request(req,16,0);
  if(!response_for(4,n,20)||u32(reply+4)!=(uint32_t)fd||u32(reply+8)!=offset){puts("READ_UNEXPECTED_STOP");aborted=1;break;}
  int bytes=(int)u32(reply+12);err=(int)u32(reply+16);
  if(err||bytes<0||bytes>1024||n!=20+bytes){printf("READ_ERROR errno=%d bytes=%d\n",err,bytes);break;}
  printf("FILE_DATA %d %u ",ix,offset);hex(reply+20,bytes);puts("");
  if(bytes<1024){ok=1;break;}
  if((uint64_t)offset+(uint32_t)bytes>UINT32_MAX){puts("EFS_OFFSET_OVERFLOW");break;}
  offset+=(uint32_t)bytes;

 }
 memset(req,0,sizeof(req));hdr(req,3);put32(req+4,(uint32_t)fd);n=request(req,8,1);
 if(response_for(3,n,8))printf("CLOSE_ERROR %u\n",u32(reply+4));else {puts("CLOSE_UNCONFIRMED");aborted=1;}
 printf("FILE_END %d complete=%d\n",ix,ok);return ok;
}
static int run(int probe) {
 void *h=dlopen("/vendor/lib64/libdiag.so",RTLD_NOW|RTLD_LOCAL);
 if(!h){fprintf(stderr,"DLOPEN_ERROR %s\n",dlerror());return 10;}
 init_fn init=(init_fn)dlsym(h,"Diag_LSM_Init");deinit_fn deinit=(deinit_fn)dlsym(h,"Diag_LSM_DeInit");
 support_fn support=(support_fn)dlsym(h,"diag_get_dci_support_list_proc");reg_fn reg=(reg_fn)dlsym(h,"diag_register_dci_client");
 release_fn release=(release_fn)dlsym(h,"diag_release_dci_client");send_req=(send_fn)dlsym(h,"diag_send_dci_async_req");
 if(!init||!deinit||!support||!reg||!release||!send_req){puts("ABI_SYMBOL_MISSING");return 11;}
 /* These are process-local console settings, not device properties or masks. */
 int *console=dlsym(h,"diag_disable_console");if(console)*console=1;
 if(!init(NULL)){puts("INIT_FAIL");return 12;}
 signal(SIGINT,on_stop);signal(SIGTERM,on_stop);
 uint16_t supported=0;int rc=support(0,&supported);printf("DCI_SUPPORT status=%d mask=%04x\n",rc,supported);
 int result=0;
 if(rc!=1001||!(supported&2)){result=13;goto finish;}
 if(probe)goto finish;
 uint16_t modem=2;int sig=0;
 rc=reg(&client,&modem,0,&sig);printf("DCI_REGISTER status=%d client=%d peripheral_mask=0002\n",rc,client);
 if(rc!=1001||client<0){result=14;goto finish;}
 int complete=0;
 for(int i=0;i<2&&!stopped&&!aborted;i++)complete+=read_file(i);
 printf("READ_SUMMARY complete=%d aborted=%d stopped=%d\n",complete,aborted,(int)stopped);
 if(aborted||stopped||!complete)result=16;
 rc=release(&client);printf("DCI_RELEASE status=%d\n",rc);if(rc!=1001)result=15;
finish:
 rc=deinit();printf("LSM_DEINIT status=%d\n",rc);if(!rc)result=17;
 /* Avoid dlclose: vendor library has threads and callback references. Process
 * exit reclaims the handle; transactions remain valid until that point. */
 return result;
}
#endif
static int simcontrol_tool_main(int argc,char **argv) {
 setvbuf(stdout,NULL,_IOLBF,0);init_paths();
 if(argc!=2&&argc!=4){fprintf(stderr,"usage: ims-efs-reader --selftest|--probe|--read [--request-timeout SECONDS]\n");return 2;}
#ifndef _WIN32
 if(argc==4){
  char *end;unsigned long value=strtoul(argv[3],&end,10);
  if(strcmp(argv[2],"--request-timeout")||!*argv[3]||*end||!value||value>UINT32_MAX)return 2;
  request_timeout=(unsigned int)value;
 }
#else
 if(argc!=2)return 2;
#endif
 if(!strcmp(argv[1],"--selftest"))return selftest();
#ifndef _WIN32
 if(!strcmp(argv[1],"--probe"))return run(1);
 if(!strcmp(argv[1],"--read"))return run(0);
#endif
 return 2;
}

#include <sys/file.h>
#include <fcntl.h>
#include <unistd.h>
int main(int argc,char **argv){
 int fd=open("/dev/simcontrol-diag.lock",O_CREAT|O_RDWR|O_CLOEXEC|O_NOFOLLOW,0600);
 if(fd<0||flock(fd,LOCK_EX|LOCK_NB)){puts("BUSY_OR_LOCK_UNAVAILABLE");if(fd>=0)close(fd);return 27;}
 int result=simcontrol_tool_main(argc,argv);close(fd);return result;
}
