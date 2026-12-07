create table app_user (
    id       varchar(32) primary key,
    name     varchar(64) not null,
    language varchar(8),
    unread   int         not null default 0
);
