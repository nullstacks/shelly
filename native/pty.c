#include <string.h>
#include <jni.h>
#include <fcntl.h>
#include <unistd.h>
#include <stdlib.h>
#include <sys/wait.h>
#include <sys/ioctl.h>
#include <signal.h>
#include <errno.h>
#include <stdio.h>

// Start an isolated terminal process. Only the slave descriptor survives exec.
JNIEXPORT jlong JNICALL Java_com_shelly_app_data_Pty_launch(JNIEnv *e,jobject self,jobjectArray args) {
  char *v[5]={0};
  for(int i=0;i<5;i++){
    jstring s=(*e)->GetObjectArrayElement(e,args,i);
    const char *str=(*e)->GetStringUTFChars(e,s,0);
    if(!str)return -1;
    v[i]=strdup(str);
    (*e)->ReleaseStringUTFChars(e,s,str);
    if(!v[i])return -1;
  }
  int fd=posix_openpt(O_RDWR|O_NOCTTY|O_CLOEXEC);
  int slave=-1;
  pid_t child=-1;
  char path[128];
  struct winsize size={24,80,0,0};
  if(fd>=0 && grantpt(fd)==0 && unlockpt(fd)==0 && ptsname_r(fd,path,sizeof path)==0)
    slave=open(path,O_RDWR|O_NOCTTY|O_CLOEXEC);
  if(slave>=0){
    ioctl(slave,TIOCSWINSZ,&size);
    child=fork();
    if(child==0){
      char *argv[]={v[0],v[1],v[2],NULL};
      char *env[]={v[3],v[4],"TERM=xterm-256color","LANG=C.UTF-8","LC_ALL=C.UTF-8",NULL};
      close(fd);
      setsid();
      ioctl(slave,TIOCSCTTY,0);
      for(int i=0;i<3;i++)dup2(slave,i);
      close(slave);
      execve(argv[0],argv,env);
      _exit(127);
    }
    close(slave);
  }
  memset(v[3],0,strlen(v[3]));
  for(int i=0;i<5;i++)free(v[i]);
  if(child<0){if(fd>=0)close(fd);return -1;}
  return ((jlong)child<<32)|fd;
}
JNIEXPORT void JNICALL Java_com_shelly_app_data_Pty_resize(JNIEnv *e,jobject self,jint fd,jint cols,jint rows){
  struct winsize size={rows,cols,0,0};ioctl(fd,TIOCSWINSZ,&size);
}
JNIEXPORT void JNICALL Java_com_shelly_app_data_Pty_finish(JNIEnv *e,jobject self,jint pid){
  if(pid<=1)return;
  if(waitpid(pid,NULL,WNOHANG)==0){
    kill(pid,SIGHUP);
    for(int i=0;i<15;i++){if(waitpid(pid,NULL,WNOHANG)!=0)return;usleep(20000);}
    kill(pid,SIGKILL);
    while(waitpid(pid,NULL,0)<0&&errno==EINTR){}
  }
}
