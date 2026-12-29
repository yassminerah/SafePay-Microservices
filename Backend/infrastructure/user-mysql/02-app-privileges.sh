#!/bin/sh
(
set -eu
case "$MYSQL_DATABASE:$MYSQL_USER" in
  *[!a-zA-Z0-9_:]*) echo "Invalid database identifiers" >&2; exit 1 ;;
esac
grant_database=$(printf '%s' "$MYSQL_DATABASE" | sed 's/_/\\_/g')
MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql --protocol=socket -u root <<SQL
REVOKE ALL PRIVILEGES, GRANT OPTION FROM '$MYSQL_USER'@'%';
GRANT SELECT, INSERT, UPDATE ON \`$grant_database\`.* TO '$MYSQL_USER'@'%';
SQL
)
