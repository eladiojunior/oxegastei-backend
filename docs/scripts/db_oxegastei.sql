use db_oxegastei;

db.createUser({
    user: 'CHANGE_ME_DATABASE_USER',
    pwd: 'CHANGE_ME_USE_A_STRONG_PASSWORD',
    roles: [
        {
            role: 'readWrite',
            db: 'db_oxegastei'
            }
        ]
    });