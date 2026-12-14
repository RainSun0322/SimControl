// SPDX-License-Identifier: GPL-3.0
// DIAG transport from iniwex5/VoWiFiX, 990ba9b046b472ac7941d4a87262ccf15dc20df9.
#define main upstream_cli_main
#include "vowifix_efs.c"
#undef main
#include <sys/wait.h>

static const char sip[] = "/nv/item_files/ims/ims_sip_config";
static const char sip_second[] = "/nv/item_files/ims/ims_sip_config_Subscription01";
static const char dir[] = "/data/adb/simcontrol-venus";
enum { SIZE = 1024, ISO = 0x3e };

static int iso_pair(const uint8_t *s) {
    return s[0]>='A' && s[0]<='Z' && s[1]>='A' && s[1]<='Z';
}

static int field_valid(const uint8_t *s) {
    return (iso_pair(s) || (!s[0] && !s[1])) && !memcmp(s+2,(uint8_t[8]){0},8);
}

static int supported(const char *target) {
    pid_t p = fork();
    if (p < 0) return 0;
    if (!p) {
        execl("/system/bin/sh","sh","-c",
            "PATH=/system/bin; [ \"$(getprop ro.product.device)\" = venus ] && "
            "[ \"$(getprop ro.build.version.incremental)\" = OS2.0.3.0.UKBMIXM ] && "
            "[ \"$(sha256sum /vendor/firmware_mnt/image/modem.mdt | cut -d' ' -f1)\" = "
            "5e5f7e02db335b80bac820c4a6c436daea8b17b53460f7b639a713f5fa458de9 ] && "
            "{ [ -z \"$0\" ] || { [ \"$(getprop gsm.sim.state | cut -d, -f1)\" = LOADED ] && "
            "[ \"$(getprop gsm.sim.operator.iso-country | cut -d, -f1 | tr a-z A-Z)\" = \"$0\" ] && "
            "[ \"$(settings get global airplane_mode_on)\" = 1 ]; }; }",
            target ? target : "", (char *)NULL);
        _exit(127);
    }
    int status;
    return waitpid(p,&status,0)==p && WIFEXITED(status) && !WEXITSTATUS(status);
}

static int snapshot_file(diag_ctx_t *c, const char *path, uint8_t *out) {
    uint8_t *buf = NULL;
    size_t n = 0;
    int ok = !efs_read_all_mem(c,path,&buf,&n) && n == SIZE;
    if (ok) memcpy(out,buf,SIZE);
    free(buf);
    return ok;
}

static int snapshot(diag_ctx_t *c, uint8_t *out) {
    return snapshot_file(c,sip,out);
}

static int backup(const uint8_t *data, int create, uint8_t *saved) {
    struct stat st;
    if (mkdir(dir,0700) && errno != EEXIST) return 0;
    int d = open(dir,O_DIRECTORY|O_NOFOLLOW|O_RDONLY);
    if (d < 0 || fstat(d,&st) || st.st_uid || (st.st_mode & 077)) return 0;
    const char *name = "sip0-OS2.0.3.0.UKBMIXM.bin";
    int created = 0;
    if (create) {
        int fd = openat(d,name,O_WRONLY|O_CREAT|O_EXCL|O_NOFOLLOW,0600);
        if (fd >= 0) {
            int ok = write(fd,data,SIZE)==SIZE && !fsync(fd);
            if (close(fd) || !ok || fsync(d)) return 0;
            created=1;
        } else if (errno != EEXIST) return 0;
    }
    uint8_t old[SIZE];
    int fd = openat(d,name,O_RDONLY|O_NOFOLLOW);
    close(d);
    if (fd < 0) return 0;
    int valid = !fstat(fd,&st) && S_ISREG(st.st_mode) && !st.st_uid && !(st.st_mode & 077)
        && st.st_size==SIZE && read(fd,old,SIZE)==SIZE && field_valid(old+ISO);
    close(fd);
    if(created && (!valid || memcmp(old,data,SIZE))) return 0;
    if(valid)memcpy(saved,old+ISO,2);
    return valid;
}

static int put_iso(diag_ctx_t *c, const uint8_t *iso) {
    uint8_t body[8+sizeof sip] = {1}; // O_WRONLY
    int32_t r[1024] = {0};
    memcpy(body+8,sip,sizeof sip);
    int n = send_efs_cmd(c,EFS2_DIAG_OPEN,body,sizeof body,(uint8_t *)r,sizeof r);
    if (n<12 || r[1]<0 || r[2]) return 0;
    int32_t fd = r[1], off = ISO;
    memcpy(body,&fd,4);
    memcpy(body+4,&off,4);
    memcpy(body+8,iso,2);
    n = send_efs_cmd(c,EFS2_DIAG_WRITE,body,10,(uint8_t *)r,sizeof r);
    int ok = n>=20 && r[1]==fd && r[2]==ISO && r[3]==2 && !r[4];
    n = send_efs_cmd(c,EFS2_DIAG_CLOSE,(uint8_t *)&fd,4,(uint8_t *)r,sizeof r);
    return ok && n>=8 && !r[1];
}

static const char *display(const uint8_t *s) {
    return s[0] ? (const char *)s : "--";
}

static int operate(diag_ctx_t *c, int action, const char *target) {
    uint8_t orig[SIZE], now[SIZE], expected[SIZE];
    uint8_t saved[2];
    if (!snapshot(c,orig) || !field_valid(orig+ISO)) return 10;
    if (action==2 && !backup(orig,0,saved)) return 12;
    const uint8_t *goal=action==1 ? (const uint8_t *)target : saved;
    if (!action || !memcmp(orig+ISO,goal,2)) {
        printf("country=%.2s changed=0\n",display(orig+ISO));
        return 0;
    }
    if (action==1 && (!backup(orig,1,saved) || !supported(target))) return 12;
    if (!snapshot(c,now) || memcmp(orig,now,SIZE)) return 13;
    memcpy(expected,orig,SIZE);
    memcpy(expected+ISO,goal,2);
    int ack = put_iso(c,expected+ISO);
    if (!snapshot(c,now)) return 14;
    if (!ack || memcmp(expected,now,SIZE)) {
        if (memcmp(now+ISO,orig+ISO,2) &&
            (!put_iso(c,orig+ISO) || !snapshot(c,now) || memcmp(now+ISO,orig+ISO,2))) return 15;
        return 16;
    }
    printf("country=%.2s changed=1 verified=1024\n",display(now+ISO));
    return 0;
}

int main(int argc,char **argv) {
    if (argc<2 || geteuid()) return 2;
    if (argc==2 && (!strcmp(argv[1],"nas0") || !strcmp(argv[1],"nas1"))) {
        set_cmd_timeout_sec(5);
        return qmi_query_cell_status(argv[1][3]=='0'?REFRESH_SLOT_0:REFRESH_SLOT_1)==0 ? 0 : 6;
    }
    int action = !strcmp(argv[1],"read") ? 0 : !strcmp(argv[1],"sync") ? 1 :
                 !strcmp(argv[1],"restore") ? 2 : !strcmp(argv[1],"read1") ? 3 : -1;
    if (action<0 || argc!=(action==1?3:2)) return 2;
    const char *target=action==1?argv[2]:NULL;
    if(target && (strlen(target)!=2 || !iso_pair((const uint8_t *)target)))return 2;
    if (!supported(target)) return 3;
    signal(SIGPIPE,SIG_IGN);
    umask(077);
    if (mkdir(dir,0700) && errno!=EEXIST) return 4;
    struct stat st;
    if (lstat(dir,&st) || !S_ISDIR(st.st_mode) || st.st_uid || (st.st_mode&077)) return 4;
    int busy=0, lock=acquire_diag_lock("/data/adb/simcontrol-venus/diag.lock",3000,&busy);
    if (lock<0) return 4;
    set_cmd_timeout_sec(12);
    diag_ctx_t c;
    if (diag_open(&c,DIAG_BACKEND_DIAG_ROUTER,DIAG_MODE_AUTO)) return 5;
    int result;
    if(action==3) {
        uint8_t buf[SIZE];
        result=snapshot_file(&c,sip_second,buf) && field_valid(buf+ISO) ? 0 : 10;
        if(!result)printf("country=%.2s changed=0\n",display(buf+ISO));
    } else result=operate(&c,action,target);
    diag_close(&c);
    close(lock);
    if (result) fprintf(stderr,"country_error=%d\n",result);
    return result;
}
