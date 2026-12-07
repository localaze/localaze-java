-- Stored the service's own way: AZ is a tag, RUS needs the alias in application.yml.
insert into app_user (id, name, language, unread) values
    ('ayan', 'Ayan', 'AZ', 3),
    ('ivan', 'Ivan', 'RUS', 21),
    ('sam', 'Sam', null, 1);
