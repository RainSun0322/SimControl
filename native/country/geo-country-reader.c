/* OEM pointer-chain reads for current verified raphael EEA firmware. No writes. */
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#ifndef TARGET_SLOT
#define TARGET_SLOT 0
#endif
#if TARGET_SLOT != 0 && TARGET_SLOT != 1
#error Unsupported target slot
#endif

static uint32_t u32(const unsigned char *p){return (uint32_t)p[0]|((uint32_t)p[1]<<8)|((uint32_t)p[2]<<16)|((uint32_t)p[3]<<24);}
static void put32(unsigned char *p,uint32_t x){for(int i=0;i<4;i++)p[i]=(unsigned char)(x>>(8*i));}
static void hex(const unsigned char *p,int n){for(int i=0;i<n;i++)printf("%02x",p[i]);}
/* 512 is the OEM response payload capacity, not a session read budget. */
static int readable_span(uint32_t p,uint32_t n){return p!=0&&n!=0&&(uint64_t)p+n<=UINT64_C(0x100000000);}
static int object_span(uint32_t p,uint32_t n){return !(p&3)&&readable_span(p,n);}
static int valid_request(const unsigned char *p,int n){
 return n==12&&p[0]==0x4b&&p[1]==0xfb&&p[2]==6&&p[3]==3&&
        u32(p+8)<=512&&readable_span(u32(p+4),u32(p+8));
}
static int valid_response(const unsigned char *p,int n,uint32_t count){return n==524&&p[0]==0x4b&&p[1]==0xfb&&p[2]==6&&p[3]==3&&u32(p+4)==1&&u32(p+8)==count;}
static int selftest(void){
 unsigned char p[12]={0x4b,0xfb,6,3};put32(p+4,0xd000c9ec);put32(p+8,16);
 if(!valid_request(p,12))return 1;
 hex(p,12);puts("");
 for(int i=0;i<4;i++){unsigned char orig=p[i];for(int c=0;c<256;c++){p[i]=(unsigned char)c;if(c!=orig&&valid_request(p,12))return 2;}p[i]=orig;}
 put32(p+8,512);if(!valid_request(p,12))return 3;
 if(object_span(0,16)||object_span(0xfffffff0,512)||object_span(0x90561601,16))return 4;
 /* Different boots may allocate in any mapped region. No read quota. */
 const uint32_t addresses[]={0x8ef00000,0x90561600,0xc90cb9a0,0xcd342200,0xa1000000};
 for(int i=0;i<1000;i++){put32(p+4,addresses[i%5]);if(!valid_request(p,12))return 5;}
 put32(p+8,513);if(valid_request(p,12)||valid_request(p,11))return 6;
 put32(p+8,0);if(valid_request(p,12))return 7;
 unsigned char r[524]={0x4b,0xfb,6,3};put32(r+4,1);put32(r+8,512);
 if(!valid_response(r,524,512)||valid_response(r,523,512)||valid_response(r,524,40))return 8;
 puts("SELFTEST_PASS: read-only protocol, reboot-independent pointers, no read quota, overflow/response checks");return 0;
}

typedef int (*memory_reader)(uint32_t,uint32_t,unsigned char *);
static memory_reader read_memory;
static unsigned long long requests,bytes_read;
static int peek(uint32_t address,unsigned char *data,const char *label,uint32_t count){
 if(count>512||!readable_span(address,count)){puts("ADDRESS_INVALID_STOP");return 0;}
 if(!read_memory(address,count,data))return 0;
 requests++;bytes_read+=count;
 printf("MEM label=%s address=%08x bytes=",label,address);hex(data,(int)count);puts("");return 1;
}
static int read_snapshot(void){
 unsigned char b[16],slots[16],geo[16],after[16],cache[552];
 unsigned char stored[16],pointer[16],dynamic[8],cache_pointer[16];
 static const unsigned char signature[6]={0xcc,1,0x43,0x4e,0,0};
 if(!peek(0xd000c9ec,b,"firmware_460_CN_probe",16)||memcmp(b,signature,6)){puts("SIGNATURE_STOP");return 0;}
 if(!peek(0xc64f1220,slots,"singo_instance_slots",16))return 0;
 uint32_t s=u32(slots+4*TARGET_SLOT);
 if(!s){puts("SINGO_INSTANCE_NULL");return 0;}
 /* Only pointer width, object alignment and overflow are invariant across boots. */
 if(!object_span(s,0x4430)){puts("SINGO_POINTER_STOP");return 0;}
 if(!peek(s,b,"singo_vtable",16)||u32(b)!=0xc2ab7eec){puts("SINGO_TYPE_STOP");return 0;}
 if(!peek(s+0x4418,b,"subscription_identity",16)||u32(b)!=(TARGET_SLOT+1)||u32(b+4)){puts("SINGO_SUB_STOP");return 0;}
 if(!peek(s+0x43c8,stored,"stored_country_string",16)||!peek(s+0x4390,pointer,"dynamic_country_pointer",16))return 0;
 uint32_t d=u32(pointer+8);
 /* A char pointer need not be aligned. It comes from this boot's typed object. */
 if(d&&!peek(d,dynamic,"dynamic_country_string",8))return 0;
 if(!d)puts("DYNAMIC_COUNTRY_NULL");
 if(!peek(0xc64f1340,geo,"geo_instance_slots",16))return 0;
 uint32_t g=u32(geo+4*TARGET_SLOT),c=0;
 printf("GEO_INSTANCE pointer=%08x\n",g);
 if(g){
  if(!object_span(g,0x50)){puts("GEO_POINTER_STOP");return 0;}
  if(!peek(g,b,"geo_vtable",16)||u32(b)!=0xc2abf33c){puts("GEO_TYPE_STOP");return 0;}
  if(!peek(g+0x40,b,"geo_subscription_identity",16)||u32(b)!=(TARGET_SLOT+1)||u32(b+4)){puts("GEO_SUB_STOP");return 0;}
  if(!peek(g+0x24,cache_pointer,"geo_cache_pointer",16))return 0;
  c=u32(cache_pointer);
  if(c){
   if(!readable_span(c,552)){puts("CACHE_POINTER_STOP");return 0;}
   if(!peek(c,cache,"geo_cache_0",512)||!peek(c+512,cache+512,"geo_cache_512",40))return 0;
  }else puts("GEO_CACHE_NULL");
 }else puts("GEO_INSTANCE_NULL");
 /* Recheck the selected slot, pointers and country values to reject a torn sample.
  * Another slot changing does not invalidate this target. Caller may read again. */
 if(g&&(!peek(g+0x24,after,"geo_cache_pointer_recheck",16)||u32(after)!=c)){puts("CACHE_UNSTABLE_STOP");return 0;}
 if(!peek(0xc64f1340,after,"geo_slots_recheck",16)||u32(after+4*TARGET_SLOT)!=g){puts("GEO_UNSTABLE_STOP");return 0;}
 if(!peek(s+0x4390,after,"dynamic_pointer_recheck",16)||u32(after+8)!=d){puts("DYNAMIC_UNSTABLE_STOP");return 0;}
 if(d&&(!peek(d,after,"dynamic_string_recheck",8)||memcmp(dynamic,after,8))){puts("DYNAMIC_UNSTABLE_STOP");return 0;}
 if(!peek(s+0x43c8,after,"stored_string_recheck",16)||memcmp(stored,after,16)){puts("STORED_UNSTABLE_STOP");return 0;}
 if(!peek(0xc64f1220,after,"singo_slots_recheck",16)||u32(after+4*TARGET_SLOT)!=s){puts("SINGO_UNSTABLE_STOP");return 0;}
 printf("SNAPSHOT requests=%llu bytes_read=%llu\n",requests,bytes_read);return 1;
}

/* Offline transport: execute the same snapshot code against fresh per-boot maps. */
struct fixture_segment {uint32_t address,size;unsigned char data[0x4430];};
static struct fixture_segment fixture[7];
static int fixture_reads,fixture_mutate;
static int fixture_read(uint32_t address,uint32_t count,unsigned char *data){
 fixture_reads++;
 if(fixture_mutate&&address==0xc64f1220&&fixture_reads>2){put32(fixture[1].data+4*TARGET_SLOT,0x12340000);}
 for(int i=0;i<7;i++){
  struct fixture_segment *f=&fixture[i];
  if(address>=f->address&&(uint64_t)address+count<=(uint64_t)f->address+f->size){
   memcpy(data,f->data+address-f->address,count);return 1;
  }
 }
 printf("FIXTURE_UNEXPECTED_READ address=%08x count=%u\n",address,count);return 0;
}
static void fixture_init(uint32_t s,uint32_t g,uint32_t d,uint32_t c,int empty){
 const uint32_t addresses[]={0xd000c9ec,0xc64f1220,0xc64f1340,s,g,d,c};
 const uint32_t sizes[]={16,16,16,0x4430,0x50,8,552};
 memset(fixture,0,sizeof(fixture));fixture_reads=0;fixture_mutate=0;requests=bytes_read=0;
 for(int i=0;i<7;i++){fixture[i].address=addresses[i];fixture[i].size=sizes[i];}
 memcpy(fixture[0].data,"\xcc\x01\x43\x4e\0\0",6);
 put32(fixture[1].data+4*TARGET_SLOT,s);put32(fixture[2].data+4*TARGET_SLOT,g);
 put32(fixture[3].data,0xc2ab7eec);put32(fixture[3].data+0x4418,TARGET_SLOT+1);
 memcpy(fixture[3].data+0x43c8,"GB",3);put32(fixture[3].data+0x4398,empty?0:d);
 put32(fixture[4].data,0xc2abf33c);put32(fixture[4].data+0x40,TARGET_SLOT+1);
 put32(fixture[4].data+0x24,empty?0:c);memcpy(fixture[5].data,"GB",3);
 fixture[6].data[0x6d]=1;memcpy(fixture[6].data+0x6e,"GB",3);
 read_memory=fixture_read;
}
static int snapshot_selftest(void){
 const uint32_t s[]={0x8ef01600,0x90561600,0xcd342200,0xa1001600};
 const uint32_t g[]={0x8ef10000,0xc90cb9a0,0xcd400000,0xb1000000};
 const uint32_t d[]={0x8ef20001,0x905eb891,0xcd500001,0xb1001001};
 const uint32_t c[]={0x8ef30000,0xc90cd000,0xcd600000,0xb1002000};
 for(int i=0;i<4;i++){
  fixture_init(s[i],g[i],d[i],c[i],0);if(!read_snapshot())return 20+i;
  printf("FIXTURE_BOOT_PASS slot=%d singo=%08x geo=%08x\n",TARGET_SLOT,s[i],g[i]);
 }
 fixture_init(s[1],g[1],d[1],c[1],1);if(!read_snapshot())return 24;
 fixture_init(s[1],g[1],d[1],c[1],0);put32(fixture[2].data+4*TARGET_SLOT,0);if(!read_snapshot())return 25;
 fixture_init(s[1],g[1],d[1],c[1],0);put32(fixture[3].data,0);if(read_snapshot())return 26;
 fixture_init(s[1],g[1],d[1],c[1],0);put32(fixture[3].data+0x4418,3);if(read_snapshot())return 27;
 fixture_init(s[1],g[1],d[1],c[1],0);fixture_mutate=1;if(read_snapshot())return 28;
 puts("SNAPSHOT_SELFTEST_PASS: moved heaps, mixed regions, unaligned strings, null cache, type/subscription/race detection");return 0;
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


static int oem_read(uint32_t address,uint32_t count,unsigned char *data){
 unsigned char req[12]={0x4b,0xfb,6,3};put32(req+4,address);put32(req+8,count);
 int n=request(req,12,0);
 if(!valid_response(reply,n,count)){puts("OEM_READ_INVALID_STOP");aborted=1;return 0;}
 memcpy(data,reply+12,count);return 1;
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
 read_memory=oem_read;
 int complete=0;
 complete=read_snapshot();
 printf("OEM_READ_SUMMARY complete=%d aborted=%d stopped=%d\n",complete,aborted,(int)stopped);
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
 setvbuf(stdout,NULL,_IOLBF,0);
 if(argc!=2&&argc!=4)return 2;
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
 if(!strcmp(argv[1],"--snapshot-selftest"))return snapshot_selftest();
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
