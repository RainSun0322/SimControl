/* Qualcomm OEM DIAG transport, derived from the device-verified implementation. */
#include "core.h"
#include <unistd.h>
#include <sys/file.h>
#include <fcntl.h>
#include <sys/system_properties.h>
static int valid_request(const unsigned char *,int);
static unsigned char expected[0x53b];
static int armed,expected_len;
static int extended_request(const unsigned char *p,int n){return armed&&n==expected_len&&!memcmp(p,expected,(size_t)n);}
static void make_invoke(uint32_t fn,const uint32_t *args,unsigned int n,int output){
 memset(expected,0,sizeof(expected));expected[0]=0x4b;expected[1]=0xfb;expected[2]=9;expected[3]=3;
 put32(expected+4,fn);expected[8]=(unsigned char)output;put32(expected+9,output?4:0);expected[0xe]=1;put32(expected+0xf,n);
 for(unsigned int i=0;i<n;i++){put32(expected+0x13+i*0x108,4);put32(expected+0x17+i*0x108,args[i]);}
 expected_len=sizeof(expected);
}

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
struct transaction { unsigned char request[0x53b],response[8192]; uintptr_t id; struct transaction *next; };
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
 if(!valid_request(p,n)||n>0x53b)return -1;
 if(!cleanup&&(stopped||aborted))return -1;
 struct transaction *t=calloc(1,sizeof(*t));if(!t)return -1;
 memcpy(t->request,p,(size_t)n);t->next=transactions;transactions=t;
 pthread_mutex_lock(&lock);t->id=++sequence;ready=0;reply_len=0;pthread_mutex_unlock(&lock);
 if(verbose){printf("TX ");hex(p,n);puts("");fflush(stdout);}
 int rc=send_req(client,t->request,n,t->response,sizeof(t->response),callback,(void*)t->id);
 if(rc!=1001){printf("SEND_ERROR %d\n",rc);aborted=1;return -1;}
 struct timespec deadline;clock_gettime(CLOCK_REALTIME,&deadline);deadline.tv_sec+=request_timeout;
 pthread_mutex_lock(&lock);
 while(!ready){int e=pthread_cond_timedwait(&cond,&lock,&deadline);if(e==ETIMEDOUT){aborted=1;break;}if(e){aborted=1;break;}}
 int len=ready?reply_len:-1;pthread_mutex_unlock(&lock);
 if(len>0){if(verbose){printf("RX ");hex(reply,len);puts("");fflush(stdout);}}else puts("REQUEST_TIMEOUT_STOP");
 return len;
}


static int oem_read(uint32_t address,uint32_t count,unsigned char *data){
 unsigned char req[12]={0x4b,0xfb,6,3};put32(req+4,address);put32(req+8,count);
 int n=request(req,12,0);
 if(!valid_response(reply,n,count)){puts("OEM_READ_INVALID_STOP");aborted=1;return 0;}
 memcpy(data,reply+12,count);return 1;
}

static int invoke(uint32_t fn,const uint32_t *args,unsigned int argc,int output,uint32_t *ret){
 make_invoke(fn,args,argc,output);armed=1;int n=request(expected,expected_len,0);armed=0;
 if(n!=0x63e||memcmp(reply,expected,4)||u32(reply+4)!=1){puts("INVOKE_RESPONSE_STOP");return 0;}
 printf("INVOKE_ACK function=%08x output_valid=%u output_len=%u\n",fn,reply[0x535],u32(reply+0x536));
 if(output){if(reply[0x535]!=1||u32(reply+0x536)!=4)return 0;*ret=u32(reply+0x53a);printf("INVOKE_RETURN %08x\n",*ret);}
 return 1;
}

static int valid_request(const unsigned char *p,int n){
 if(extended_request(p,n))return 1;
 return n==12&&p[0]==0x4b&&p[1]==0xfb&&p[2]==6&&p[3]==3&&u32(p+8)<=512&&readable_span(u32(p+4),u32(p+8));
}
static int write_byte(uint32_t a,unsigned char value){
 memset(expected,0,sizeof(expected));expected[0]=0x4b;expected[1]=0xfb;expected[2]=7;expected[3]=3;
 put32(expected+4,a);put32(expected+8,1);expected[12]=value;expected_len=524;
 armed=1;int n=request(expected,expected_len,0);armed=0;
 return n==8&&!memcmp(reply,expected,4)&&u32(reply+4)==1;
}
static int queue_update(uint32_t handler){
 uint32_t args[]={0xd91b387c,handler,1},ret=~0U;
 return invoke(0xd90da6f0,args,3,1,&ret)&&ret==0;
}
static void wait_second(void){struct timespec d={1,0};nanosleep(&d,NULL);}
#include "firmware.h"
static int check_firmware(void){
 char device[PROP_VALUE_MAX]={0};__system_property_get("ro.product.device",device);
 if(strcmp(device,"raphael")){puts("UNSUPPORTED_DEVICE: raphael required");return 0;}
 char cmd[2048]="/system/bin/toybox sha256sum";
 for(unsigned i=0;i<sizeof(firmware_files)/sizeof(firmware_files[0]);i++){
  size_t used=strlen(cmd);int n=snprintf(cmd+used,sizeof(cmd)-used," /vendor/firmware_mnt/image/%s",firmware_files[i].name);
  if(n<0||(size_t)n>=sizeof(cmd)-used)return 0;
 }
 FILE *f=popen(cmd,"r");if(!f)return 0;
 char line[512],sha[65],path[256];int ok=1;
 for(unsigned i=0;i<sizeof(firmware_files)/sizeof(firmware_files[0]);i++){
  char expected_path[256];snprintf(expected_path,sizeof(expected_path),"/vendor/firmware_mnt/image/%s",firmware_files[i].name);
  if(!fgets(line,sizeof(line),f)||sscanf(line,"%64s %255s",sha,path)!=2||strcmp(sha,firmware_files[i].sha)||strcmp(path,expected_path)){ok=0;break;}
 }
 if(pclose(f))ok=0;
 puts(ok?"FIRMWARE_PROFILE_VERIFIED":"FIRMWARE_MISMATCH: no DIAG access performed");return ok;
}
static int run(const Options *o){
 void *h=dlopen("/vendor/lib64/libdiag.so",RTLD_NOW|RTLD_LOCAL);
 if(!h){fprintf(stderr,"DLOPEN_ERROR %s\n",dlerror());return 10;}
 init_fn init=(init_fn)dlsym(h,"Diag_LSM_Init");deinit_fn deinit=(deinit_fn)dlsym(h,"Diag_LSM_DeInit");
 support_fn support=(support_fn)dlsym(h,"diag_get_dci_support_list_proc");reg_fn reg=(reg_fn)dlsym(h,"diag_register_dci_client");
 release_fn release=(release_fn)dlsym(h,"diag_release_dci_client");send_req=(send_fn)dlsym(h,"diag_send_dci_async_req");
 if(!init||!deinit||!support||!reg||!release||!send_req){puts("ABI_SYMBOL_MISSING");return 11;}
 int *console=dlsym(h,"diag_disable_console");if(console)*console=1;
 if(!init(NULL)){puts("INIT_FAIL");return 12;}
 signal(SIGINT,on_stop);signal(SIGTERM,on_stop);
 uint16_t supported=0;int result=0,rc=support(0,&supported);
 printf("DCI_SUPPORT status=%d mask=%04x\n",rc,supported);
 if(rc!=1001||!(supported&2)){result=13;goto finish;}
 uint16_t modem=2;int sig=0;
 rc=reg(&client,&modem,0,&sig);printf("DCI_REGISTER status=%d\n",rc);
 if(rc!=1001||client<0){result=14;goto finish;}
 io=(Backend){oem_read,write_byte,queue_update,wait_second};
 if(!operate(o)||stopped||aborted)result=16;
 rc=release(&client);printf("DCI_RELEASE status=%d\n",rc);if(rc!=1001)result=15;
finish:
 rc=deinit();printf("LSM_DEINIT status=%d\n",rc);if(!rc)result=17;
 return result;
}
static int simcontrol_tool_main(int argc,char **argv){
 setvbuf(stdout,NULL,_IOLBF,0);
 if(argc==2&&(!strcmp(argv[1],"help")||!strcmp(argv[1],"--help"))){usage();return 0;}
 Options o;if(!parse_options(argc,argv,&o)){usage();return 2;}
 if(geteuid()){puts("ROOT_REQUIRED");return 3;}
 verbose=getenv("SMS_DIAG_VERBOSE")&&!strcmp(getenv("SMS_DIAG_VERBOSE"),"1");
 /* A kernel lock serializes this module's clients and is released on death.
  * It cannot serialize independent Qualcomm clients or modem SIM events. */
 int fd=open("/dev/ims-sms-flags.lock",O_CREAT|O_RDWR|O_CLOEXEC|O_NOFOLLOW,0600);
 if(fd<0||flock(fd,LOCK_EX|LOCK_NB)){puts("BUSY_OR_LOCK_UNAVAILABLE");if(fd>=0)close(fd);return 4;}
 if(!check_firmware()){close(fd);return 5;}
 int result=run(&o);close(fd);return result;
}

#include <sys/file.h>
#include <fcntl.h>
#include <unistd.h>
int main(int argc,char **argv){
 int fd=open("/dev/simcontrol-diag.lock",O_CREAT|O_RDWR|O_CLOEXEC|O_NOFOLLOW,0600);
 if(fd<0||flock(fd,LOCK_EX|LOCK_NB)){puts("BUSY_OR_LOCK_UNAVAILABLE");if(fd>=0)close(fd);return 27;}
 int result=simcontrol_tool_main(argc,argv);close(fd);return result;
}
