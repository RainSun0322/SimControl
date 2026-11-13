#include <assert.h>
#include "core.h"

typedef struct {uint32_t a,n;unsigned char b[2048];} Block;
static Block blocks[48];static int block_count,writes,queues,queue_fail,write_fail,change_after_write;
static uint32_t m[2],g[2],p[2],h[2],t[2],last_write;
static unsigned char *at(uint32_t a,uint32_t n){
 for(int i=0;i<block_count;i++)if(a>=blocks[i].a&&(uint64_t)a+n<=(uint64_t)blocks[i].a+blocks[i].n)return blocks[i].b+a-blocks[i].a;
 return NULL;
}
static unsigned char *add(uint32_t a,uint32_t n){assert(block_count<48&&n<=2048);Block *b=&blocks[block_count++];b->a=a;b->n=n;memset(b->b,0,n);return b->b;}
static void w32(uint32_t a,uint32_t v){unsigned char *b=at(a,4);assert(b);put32(b,v);}
static int rd(uint32_t a,uint32_t n,unsigned char *b){unsigned char *v=at(a,n);if(!v)return 0;memcpy(b,v,n);return 1;}
static int wr(uint32_t a,unsigned char v){
 writes++;last_write=a;if(write_fail==writes)return 0;
 unsigned char *b=at(a,1);assert(b);*b=v;
 if(change_after_write==writes)w32(m[0]+0x18,g[0]+0x100);
 return 1;
}
static int enqueue(uint32_t handler){queues++;if(queue_fail)return 0;assert(handler==h[0]||handler==h[1]);return 1;}
static void tick(void){for(int i=0;i<2;i++)w32(h[i]+0x418,*at(g[i]+0x27,1));}
static void seed(uint32_t relocation){
 block_count=writes=queues=queue_fail=write_fail=change_after_write=0;last_write=0;
 add(0xc64f1230,8);add(0xc6f071a4,8);add(0xc6f07224,8);
 for(int i=0;i<2;i++){
  m[i]=0xf1000000+relocation+(uint32_t)i*0x10000;g[i]=m[i]+0x1000;p[i]=m[i]+0x2000;h[i]=m[i]+0x3000;t[i]=m[i]+0x4000;
  add(m[i],0x700);add(g[i],0x200);add(p[i],32);add(h[i],0x440);add(t[i],24);
  w32(0xc64f1230+4*i,m[i]);w32(0xc6f071a4+4*i,p[i]);w32(0xc6f07224+4*i,h[i]);
  w32(m[i],0xc2ab89f8);w32(m[i]+0x18,g[i]);w32(m[i]+0x680,i+1);
  w32(p[i],0xc277c6b0);w32(p[i]+8,i+1);w32(p[i]+16,0x11011004);w32(p[i]+20,0x80000003);w32(p[i]+28,1);
  w32(h[i],0xc2792c68);w32(h[i]+16,i+1);w32(h[i]+28,t[i]);w32(h[i]+0x408,2);w32(h[i]+0x414,1);
  w32(t[i],i+1);w32(t[i]+20,h[i]);
 }
 add(0xc5ece0b8,4);w32(0xc5ece0b8,0xc8d2d9e0);add(0xc8d2d9e0,0x800);
 w32(0xc8d2d9e0,1);w32(0xc8d2d9e0+0x7d0,0xc4a42860);w32(0xc8d2d9e0+0x7d4,0x101);w32(0xc8d2d9e0+0x7d8,0xc8d2d9e0+0x7e0);w32(0xc8d2d9e0+0x7e0,0xc90da820);
 add(0xc682a740,16);w32(0xc682a740,0xc4a42860);w32(0xc682a744,0xd90dab34);w32(0xc682a748,0xd90dab18);
 #include "code_fixture.h"
 io=(Backend){rd,wr,enqueue,tick};
}
static Options opt(int slot,int master,int home,int roaming,int sync){return (Options){.slot=slot,.master=master,.home=home,.roaming=roaming,.sync=sync};}
int main(void){
 Options o;Snapshot s;
 char *good[]={"smsctl","set","2","--master","1","--home-sms","0","--sync"};
 assert(parse_options(8,good,&o)&&o.slot==2&&o.master==1&&o.home==0&&o.roaming==-1&&o.sync);
 char *bad[]={"smsctl","set","1","--master","1junk"};assert(!parse_options(5,bad,&o));
 char *dup[]={"smsctl","set","1","--master","1","--master","0"};assert(!parse_options(7,dup,&o));
 char *invalid[]={"smsctl","enable","all"};assert(!parse_options(3,invalid,&o));
 char *enable[]={"smsctl","enable","1"};assert(parse_options(3,enable,&o)&&o.sync&&o.master==1&&o.home==1&&o.roaming==1);
 assert(sms_bit(0xfffffffbu,1)==0xffffffffu&&sms_bit(0xffffffffu,0)==0xfffffffbu);

 seed(0);o=(Options){.read=1,.master=-1,.home=-1,.roaming=-1};assert(operate(&o)&&!writes&&!queues);
 w32(0xc64f1234,0);w32(0xc6f071a8,0);w32(0xc6f07228,0);assert(operate(&o));o=opt(2,1,1,1,1);assert(!operate(&o)&&!writes);
 seed(0);o=opt(1,1,1,1,1);assert(operate(&o)&&writes==3&&queues==1);assert(snapshot(1,&s)&&s.master==1&&s.cached==1&&s.home==0x80000007&&s.roaming==5);assert(snapshot(2,&s)&&s.master==0&&s.cached==0&&s.home==0x80000003);
 o=opt(1,0,0,0,1);assert(operate(&o)&&writes==6&&queues==2);assert(snapshot(1,&s)&&!s.master&&!s.cached&&s.home==0x80000003&&s.roaming==1);
 seed(0x200000);o=opt(2,1,1,1,1);assert(operate(&o));assert(last_write==p[1]+0x1c&&snapshot(2,&s)&&s.cached==1&&snapshot(1,&s)&&!s.master);
 seed(0);o=opt(1,1,-1,-1,0);assert(operate(&o)&&writes==1&&!queues&&snapshot(1,&s)&&s.master==1&&!s.cached);
 o=opt(1,-1,-1,-1,1);assert(operate(&o)&&writes==1&&queues==1&&snapshot(1,&s)&&s.cached==1);
 assert(operate(&o)&&queues==2); /* Explicit sync queues even on an equal cache. */
 seed(0);w32(h[0]+16,2);o=opt(1,1,1,1,1);assert(!operate(&o)&&!writes&&!queues);
 seed(0);w32(p[0],0);assert(!operate(&o)&&!writes);
 seed(0);w32(p[0]+16,0);assert(!operate(&o)&&!writes);
 seed(0);*at(0xd91b387c,1)^=1;assert(!operate(&o)&&!writes&&!queues);
 seed(0);w32(0xc8d2d9e0+0x7d8,0);assert(!operate(&o)&&!writes);
 seed(0);write_fail=2;assert(!operate(&o)&&writes==2&&!queues);assert(*at(g[0]+0x27,1)==1&&u32(at(p[0]+0x14,4))==0x80000003);
 seed(0);change_after_write=1;assert(!operate(&o)&&writes==1&&!queues);
 seed(0);queue_fail=1;assert(!operate(&o)&&writes==3&&queues==1&&snapshot(1,&s)&&!s.cached&&s.master==1);
 char *services[]={"smsctl","services","1","5","5"};
 assert(parse_options(5,services,&o)&&o.master==-1&&o.sync&&o.services);
 seed(0);w32(p[0]+20,0x80008fff);assert(operate(&o));assert(snapshot(1,&s)&&s.home==0x80000805&&s.roaming==5&&s.master==0&&s.cached==0);
 char *video[]={"smsctl","services","2","2","256"};assert(parse_options(5,video,&o)&&o.master==-1);
 *at(g[1]+0x27,1)=1;w32(h[1]+0x418,1);
 assert(operate(&o));assert(snapshot(2,&s)&&s.home==0x80000002&&s.roaming==256&&s.master==1&&s.cached==1);
 assert(snapshot(1,&s)&&s.home==0x80000805&&s.roaming==5&&!s.master&&!s.cached);
 /* Master-only operations preserve both full masks and the other slot. */
 char *master_on[]={"smsctl","set","1","--master","1","--sync"};
 assert(parse_options(6,master_on,&o)&&o.home==-1&&o.roaming==-1&&!o.services);
 int previous_writes=writes;assert(operate(&o)&&writes==previous_writes+1);
 assert(snapshot(1,&s)&&s.master==1&&s.cached==1&&s.home==0x80000805&&s.roaming==5);
 char *master_off[]={"smsctl","set","1","--master","0","--sync"};
 assert(parse_options(6,master_off,&o));assert(operate(&o)&&writes==previous_writes+2);
 assert(snapshot(1,&s)&&s.master==0&&s.cached==0&&s.home==0x80000805&&s.roaming==5);
 assert(snapshot(2,&s)&&s.master==1&&s.cached==1&&s.home==0x80000002&&s.roaming==256);
 char *unknown[]={"smsctl","services","1","2048","5"};assert(!parse_options(5,unknown,&o));
 char *overflow[]={"smsctl","services","1","9999999999999","5"};assert(!parse_options(5,overflow,&o));
 char *injection[]={"smsctl","services","1","5;id","5"};assert(!parse_options(5,injection,&o));
 puts("PASS: independent master/services, CLI validation, read-only, null slot, enable/disable, bit preservation, dual-slot isolation, relocated heap, explicit sync, identity/code/context rejection, partial failures and no stale rollback");
 return 0;
}
