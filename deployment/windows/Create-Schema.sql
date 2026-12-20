whenever sqlerror exit failure rollback
whenever oserror exit failure rollback
set echo off verify off define off
begin
  if sys_context('USERENV','CON_NAME') <> 'FREEPDB1' then
    raise_application_error(-20001,'Expected FREEPDB1');
  end if;
  execute immediate 'create user AUSHADHI identified by "Aa9' || substr(rawtohex(sys_guid()),1,24) || '" default tablespace USERS quota 500M on USERS account lock';
end;
/
prompt Choose an AUSHADHI database password and remember it for Start.cmd.
password AUSHADHI
grant create session, create table to AUSHADHI;
alter user AUSHADHI account unlock;
exit success
