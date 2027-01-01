"""Replay remote HFP state changes through the packaged observer, without a device."""
from pathlib import Path
import subprocess

script=Path(__file__).resolve().parents[1]/'module/speech.awk'
def data(value=1,sco='false',state='Connected',calls='',second=''):
    return f"""Profile: HeadsetService
    mAudioState: 10
Profile: HeadsetClientService
    name=HeadsetClientStateMachine state={state}
    mAudioState: {value}
    mCalls:
{calls}    mCallsUpdate:
{second}Profile: HearingAidService
  SCO occupied: {sco}
"""
def read(t,dump,relay='ready',prev=('none','0','0')):
    args=['awk']
    for k,v in zip(('now','relay','prior','since','last'),(t,relay,*prev)):
        args+=['-v',f'{k}={v}']
    fields=subprocess.check_output([*args,'-f',script],input=dump,text=True).split()
    assert len(fields)==4 and fields[3]==str(t), fields
    return fields[0],fields[1:]

for relay,limit,warning in [('ready',30,'standby'),('asking',15,'transfer')]:
    prev=['none','0','0']
    for t in [*range(100,100+limit,5),99+limit,100+limit]:
        sample=data(calls='     PRIVATE\n' if relay=='asking' else '')
        result,prev=read(t,sample,'failed' if relay=='asking' and t>105 else relay,prev)
        assert result==('pending' if t<100+limit else warning),(t,result)
    assert read(t+5,data(0),relay,prev)[0]=='idle'
    assert read(t+5,data(2,'true','AudioOn'),relay,prev)[0]=='active'
    assert read(t+13,data(),relay,prev)[1][1]==str(t+13)
    assert read(t-1,data(),relay,prev)[0]=='pending'
    for change in ('select','incoming','unknown','checking','off'):
        assert read(t+5,data(),change,prev)[1][0]=='none'
prev=('standby','70','95')
for sample in [data(calls='     PRIVATE\n'),data(sco='true'),data().replace('mCallsUpdate:',''),data().replace('mCalls:','mCalls: PRIVATE')]:
    assert read(100,sample,'ready',prev)[0]=='pending'
for sample in ['',data(9),data(sco='?'),data(state='Connecting'),data()+'Permission Denial',
               data().replace('HeadsetClientService','Other'),data()+'  SCO occupied: false\n',
               data(second='    name=HeadsetClientStateMachine state=Connected\n    mAudioState: 1\n')]:
    assert read(100,sample,'ready',prev)[0]=='unknown'
assert read(100,data(state='Disconnected'))[0]=='down'
assert read(100,data(2))[0]=='unconfirmed'
assert read(100,data(0),'select')[0]=='idle'
assert read(100,data(),'asking',prev)[0]=='pending'
assert read(100,data(1,'false','AudioOn'),'ready',prev)[0]=='standby'
print('Speech thresholds, interrupted sampling, idle, transfer, recovery and ambiguous dumps passed.')
