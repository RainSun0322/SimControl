#ifndef SMS_CORE_H
#define SMS_CORE_H
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

static int verbose;
static uint32_t u32(const unsigned char *p){return (uint32_t)p[0]|((uint32_t)p[1]<<8)|((uint32_t)p[2]<<16)|((uint32_t)p[3]<<24);}
static void put32(unsigned char *p,uint32_t x){for(int i=0;i<4;i++)p[i]=(unsigned char)(x>>(8*i));}
static void hex(const unsigned char *p,int n){for(int i=0;i<n;i++)printf("%02x",p[i]);}
static int readable_span(uint32_t p,uint32_t n){return p&&n&&(uint64_t)p+n<=UINT64_C(0x100000000);}
static int object_span(uint32_t p,uint32_t n){return !(p&3)&&readable_span(p,n);}
static int valid_response(const unsigned char *p,int n,uint32_t count){return n==524&&p[0]==0x4b&&p[1]==0xfb&&p[2]==6&&p[3]==3&&u32(p+4)==1&&u32(p+8)==count;}

#define KNOWN_SERVICES 0x87ffU
typedef struct {int read,slot,master,home,roaming,sync,services;uint32_t home_services,roaming_services;} Options;
typedef struct {
 uint32_t manager,group,policy,handler,transport,master,cached,home,roaming,state,format;
 int present;
} Snapshot;
typedef struct {
 int (*read)(uint32_t,uint32_t,unsigned char*);
 int (*write_byte)(uint32_t,unsigned char);
 int (*queue)(uint32_t);
 void (*wait_second)(void);
} Backend;
static Backend io;

static void usage(void){
 puts("smsctl read [all|1|2]\n"
      "smsctl enable 1|2\n"
      "smsctl disable 1|2\n"
      "smsctl set 1|2 [--master 0|1] [--home-sms 0|1] [--roaming-sms 0|1] [--sync]\n"
      "smsctl sync 1|2\n"
      "smsctl services 1|2 HOME_MASK ROAMING_MASK (decimal, known service bits only)\n"
      "enable/disable: update all three SMS flags, then synchronize SMSHandler.\n"
      "set: only specified flags; --sync updates the handler through the IMS thread.\n"
      "RAM only. No Wi-Fi toggle or automatic SIM/boot updates.\n"
      "SMSHandler synchronized does not by itself mean network SMS is available.");
}
static int parse_options(int argc,char **argv,Options *o){
 *o=(Options){.master=-1,.home=-1,.roaming=-1};
 if(argc<2)return 0;
 if(!strcmp(argv[1],"read")){
  o->read=1;
  if(argc==2||(argc==3&&!strcmp(argv[2],"all")))return 1;
  if(argc==3&&(!strcmp(argv[2],"1")||!strcmp(argv[2],"2"))){o->slot=argv[2][0]-'0';return 1;}
  return 0;
 }
 if(argc<3||(strcmp(argv[2],"1")&&strcmp(argv[2],"2")))return 0;
 o->slot=argv[2][0]-'0';
 if(!strcmp(argv[1],"services")){
  if(argc!=5)return 0;
  uint32_t masks[2];
  for(int i=0;i<2;i++){
   const char *v=argv[i+3];if(!*v)return 0;
   uint32_t x=0;for(;*v;v++){if(*v<'0'||*v>'9'||x>6553)return 0;x=x*10+(unsigned)(*v-'0');}
   if(x&~KNOWN_SERVICES)return 0;masks[i]=x;
  }
  o->services=1;o->home_services=masks[0];o->roaming_services=masks[1];
  o->sync=1;return 1;
 }
 if(!strcmp(argv[1],"enable")||!strcmp(argv[1],"disable")){
  if(argc!=3)return 0;
  o->master=o->home=o->roaming=!strcmp(argv[1],"enable");o->sync=1;return 1;
 }
 if(!strcmp(argv[1],"sync")){o->sync=1;return argc==3;}
 if(strcmp(argv[1],"set"))return 0;
 int seen=0;
 for(int i=3;i<argc;i++){
  if(!strcmp(argv[i],"--sync")){if(o->sync)return 0;o->sync=1;continue;}
  int *target=NULL,bit=0;
  if(!strcmp(argv[i],"--master")){target=&o->master;bit=1;}
  else if(!strcmp(argv[i],"--home-sms")){target=&o->home;bit=2;}
  else if(!strcmp(argv[i],"--roaming-sms")){target=&o->roaming;bit=4;}
  if(!target||(seen&bit)||++i>=argc||(strcmp(argv[i],"0")&&strcmp(argv[i],"1")))return 0;
  *target=argv[i][0]-'0';seen|=bit;
 }
 return seen!=0;
}
static int peek(uint32_t a,unsigned char *v,const char *label,uint32_t n){
 if(!readable_span(a,n)||n>512||!io.read(a,n,v))return 0;
 if(verbose){printf("MEM %s %08x ",label,a);hex(v,(int)n);puts("");}return 1;
}
static int slot_pointer(uint32_t table,int slot,uint32_t *p){
 unsigned char b[4];if(!peek(table+4*(uint32_t)(slot-1),b,"slot",4))return 0;*p=u32(b);return 1;
}
static int snapshot(int slot,Snapshot *s){
 unsigned char b[64],id[8];memset(s,0,sizeof(*s));
 if(!slot_pointer(0xc64f1230,slot,&s->manager)||!slot_pointer(0xc6f071a4,slot,&s->policy)||!slot_pointer(0xc6f07224,slot,&s->handler))return 0;
 if(!s->manager&&!s->policy&&!s->handler)return 1;
 if(!object_span(s->manager,0x688)||!object_span(s->policy,32)||!object_span(s->handler,0x440))return 0;
 if(!peek(s->manager,b,"manager",32)||u32(b)!=0xc2ab89f8)return 0;s->group=u32(b+0x18);
 if(!peek(s->manager+0x680,id,"subscription",8)||u32(id)!=(uint32_t)slot||u32(id+4))return 0;
 if(!object_span(s->group,64)||!peek(s->group,b,"group4",64)||b[0x27]>1)return 0;s->master=b[0x27];
 if(!peek(s->policy,b,"policy",32)||u32(b)!=0xc277c6b0||u32(b+8)!=(uint32_t)slot||u32(b+12))return 0;
 if(b[16]!=4||b[17]!=0x10||b[18]!=1||b[19]!=0x11)return 0;
 s->home=u32(b+20);s->roaming=u32(b+28);
 if(!peek(s->handler,b,"handler",32)||u32(b)!=0xc2792c68||u32(b+16)!=(uint32_t)slot||u32(b+20))return 0;s->transport=u32(b+28);
 if(!object_span(s->transport,24)||!peek(s->transport,b,"transport",24)||u32(b)!=(uint32_t)slot||u32(b+4)||u32(b+20)!=s->handler)return 0;
 if(!peek(s->handler+0x400,b,"handler_state",64)||u32(b+24)>1)return 0;
 s->cached=u32(b+24);s->state=u32(b+8);s->format=u32(b+20);
 uint32_t m,p,h;
 if(!slot_pointer(0xc64f1230,slot,&m)||!slot_pointer(0xc6f071a4,slot,&p)||!slot_pointer(0xc6f07224,slot,&h))return 0;
 if(m!=s->manager||p!=s->policy||h!=s->handler||!peek(m+0x18,b,"group_recheck",4)||u32(b)!=s->group)return 0;
 s->present=1;return 1;
}
static void show(int slot,const Snapshot *s){
 if(!s->present){printf("SMS_SLOT slot=%d objects=absent\n",slot);return;}
 printf("SMS_STATE slot=%d master=%u cached=%u home=0x%08x home_sms=%u roaming=0x%08x roaming_sms=%u state=%u format=%u\n",
 slot,s->master,s->cached,s->home,!!(s->home&4),s->roaming,!!(s->roaming&4),s->state,s->format);
 printf("SMS_OBJECTS slot=%d manager=0x%08x group=0x%08x policy=0x%08x handler=0x%08x transport=0x%08x\n",slot,s->manager,s->group,s->policy,s->handler,s->transport);
}
static int same_config(const Snapshot *a,const Snapshot *b){
 return a->present&&b->present&&a->manager==b->manager&&a->group==b->group&&a->policy==b->policy&&a->handler==b->handler&&a->transport==b->transport&&a->master==b->master&&a->home==b->home&&a->roaming==b->roaming;
}
static int check_ims_loop(void){
 unsigned char x[48],y[32];
 static const struct {uint32_t a,n;unsigned char b[32];} sig[]={
 {0xd90da6f0,28,{0x20,0x40,0x02,0x75,0x82,0x73,0x5e,0x0c,0x03,0xc7,0x80,0x49,0x1f,0x40,0x00,0x00,0x82,0x42,0x03,0x74,0x02,0xc0,0x80,0x7e,0xb6,0xcc,0x00,0x58}},
 {0xd91b387c,32,{0x0a,0x46,0x4b,0x5a,0x02,0xc0,0x9d,0xa0,0x0c,0x4b,0xfe,0x5b,0x10,0xc0,0x60,0x70,0x30,0xd7,0xed,0x5b,0x06,0x4b,0xfe,0x5b,0x00,0xc0,0x70,0x70,0x4e,0xf4,0xff,0x5b}},
 {0xd90dc1a0,24,{0xf7,0x73,0x90,0xa1,0x42,0xc0,0x92,0x91,0x00,0x40,0xa2,0x50,0x60,0xc0,0x92,0x91,0x14,0x40,0x60,0x70,0xf7,0xf5,0x90,0xa1}}};
 for(unsigned i=0;i<sizeof(sig)/sizeof(sig[0]);i++)if(!peek(sig[i].a,x,"code",sig[i].n)||memcmp(x,sig[i].b,sig[i].n))return 0;
 if(!peek(0xc5ece0b8,x,"environment_slot",4))return 0;uint32_t e=u32(x);
 if(!object_span(e,0x800)||!peek(e,x,"environment",32)||x[0]==4)return 0;
 if(!peek(e+0x7d0,x,"thread_context",48)||!u32(x)||x[4]!=1||!x[5]||u32(x+8)!=e+0x7e0)return 0;
 uint32_t tid=u32(x),enabler=u32(x+8);
 if(!peek(0xc682a740,y,"registered_thread",16)||u32(y)!=tid||u32(y+4)!=0xd90dab34||u32(y+8)!=0xd90dab18)return 0;
 if(!peek(enabler,y,"enabler",16)||!object_span(u32(y),0x1a8))return 0;return 1;
}
static uint32_t sms_bit(uint32_t mask,int on){return on?mask|4U:mask&~4U;}
/* The OEM interface has no compare-and-swap primitive. Rediscover before each
 * write and stop on a changed object/config; never roll back to stale pointers. */
static int change_field(int slot,Snapshot *expected_state,int field,int value,int *writes){
 Snapshot now;if(!snapshot(slot,&now)||!same_config(expected_state,&now)){puts("CONFIG_CHANGED_STOP");return 0;}
 int home=field==1||field==3;
 uint32_t addr=field==0?now.group+0x27:now.policy+(home?0x14:0x1c);
 uint32_t base=field==0?now.group:now.policy,n=field==0?64:32,offset=addr-base;
 uint32_t old=field==0?now.master:(home?now.home:now.roaming);
 uint32_t target=field==0?(uint32_t)value:field>=3?(old&~KNOWN_SERVICES)|(uint32_t)value:sms_bit(old,value);
 for(unsigned byte=0;byte<(field==0?1U:4U);byte++){
  if(((old>>(byte*8))&255)==((target>>(byte*8))&255))continue;
  if(!snapshot(slot,&now)||!same_config(expected_state,&now)){puts("CONFIG_CHANGED_STOP");return 0;}
  unsigned char before[64],after[64];
  if(!peek(base,before,"prewrite",n))return 0;
  if((field==0?before[offset]:u32(before+offset))!=old){puts("PREWRITE_CHANGED_STOP");return 0;}
  unsigned char next=(unsigned char)(target>>(byte*8));
  printf("WRITE_ATTEMPT slot=%d field=%s address=0x%08x before=0x%x target=0x%x\n",slot,field==0?"master":home?"home_services":"roaming_services",addr+byte,before[offset+byte],next);
  if(!io.write_byte(addr+byte,next)){puts("WRITE_RESULT_UNKNOWN_STOP");return 0;}
  ++*writes;before[offset+byte]=next;
  if(!peek(base,after,"readback",n)||memcmp(before,after,n)){puts("WRITE_READBACK_MISMATCH");return 0;}
  old=field==0?next:u32(after+offset);
  if(field==0)expected_state->master=old;else if(home)expected_state->home=old;else expected_state->roaming=old;
  if(!snapshot(slot,&now)||!same_config(expected_state,&now)){puts("POSTWRITE_CONFIG_CHANGED");return 0;}
  *expected_state=now;
 }
 return 1;
}
static int operate(const Options *o){
 Snapshot s,now;int writes=0;
 if(o->read){
  int first=o->slot?o->slot:1,last=o->slot?o->slot:2;
  for(int slot=first;slot<=last;slot++){if(!snapshot(slot,&s)){printf("SNAPSHOT_FAILED slot=%d\n",slot);return 0;}show(slot,&s);}return 1;
 }
 if(!snapshot(o->slot,&s)||!s.present){puts("TARGET_OBJECTS_UNAVAILABLE");return 0;}
 show(o->slot,&s);
 if(o->sync&&!check_ims_loop()){puts("IMS_CONTEXT_OR_CODE_MISMATCH");return 0;}
 if(o->services){
  if(!change_field(o->slot,&s,3,(int)o->home_services,&writes)||!change_field(o->slot,&s,4,(int)o->roaming_services,&writes))goto fail;
 }
 int values[]={o->master,o->home,o->roaming};
 for(int i=0;i<3;i++)if(values[i]>=0&&!change_field(o->slot,&s,i,values[i],&writes))goto fail;
 if(o->sync){
  if(!snapshot(o->slot,&now)||!same_config(&s,&now)){puts("PRESYNC_CONFIG_CHANGED");goto fail;}
  /* Always enqueue on an explicit sync, including when cached already equals
   * master: a policy-only change can still need downstream propagation. */
  if(!io.queue(s.handler)){puts("QUEUE_FAILED_OR_RESULT_UNKNOWN_NO_RETRY");goto fail;}
  puts("IMS_CALLBACK_QUEUE_ACCEPTED");
  for(int i=0;i<15;i++){
   io.wait_second();
   if(!snapshot(o->slot,&now)||!same_config(&s,&now)){puts("CONFIG_CHANGED_DURING_SYNC");goto fail;}
   if(now.cached==s.master){s=now;puts("SMS_HANDLER_MATCHES_MASTER_AFTER_QUEUE");goto done;}
  }
  puts("SMS_HANDLER_SYNC_TIMEOUT");goto fail;
 }
 if(!snapshot(o->slot,&now)||!same_config(&s,&now))goto fail;s=now;
done:
 show(o->slot,&s);printf("RESULT success=1 confirmed_writes=%d sync_requested=%d\n",writes,o->sync);return 1;
fail:
 printf("RESULT success=0 confirmed_writes=%d partial_changes_possible=1\n",writes);return 0;
}
#endif
