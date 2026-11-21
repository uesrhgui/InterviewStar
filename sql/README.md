# InterviewStar SQL 初始化

`interviewstar_init.sql` 用于创建本地 `interviewstar` 数据库和第一阶段业务表。
脚本可重复执行，不会删除已有数据。

## 执行

```bash
cd /path/to/InterviewStar
mysql -u root -p < sql/interviewstar_init.sql
```

如果本地 MySQL 用户名不是 `root`，请替换为有权限创建数据库和数据表的账号。

## 验证

```bash
mysql -u root -p interviewstar -e "SHOW TABLES;"
```

预期数据表：

```text
interview_question
interview_report
interview_session
question
question_bank
question_bank_question
question_import_task
question_index_outbox
user_weak_point
users
```
