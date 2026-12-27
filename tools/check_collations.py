"""Check Flyway collation changes and simple Mapper comparisons. No database connection."""
import argparse
from collections import Counter, defaultdict
from pathlib import Path
import re
import sys

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / 'src/main/resources'
DEFAULT = 'utf8mb4_0900_ai_ci'
EXACT = 'utf8mb4_0900_bin'
ALLOWED = {DEFAULT, EXACT, 'ascii_bin'}
OWNERS = {'person_id': 'person_profile.id', 'organization_id': 'person_organization.id'}


class Inventory:
    def __init__(self, path):
        rows = [line.split('\t') for line in path.read_text(encoding='utf-8-sig').splitlines()]
        if not rows or rows[0][0] != 'schema' or rows[-1] != ['end', rows[0][1]]:
            raise ValueError(f'{path}: missing or incomplete inventory')
        _, self.name, self.default, self.server, self.mysql = rows[0]
        self.history, self.tables, self.columns = {}, {}, {}
        self.unique = defaultdict(list)
        self.references = []
        for kind, *fields in rows[1:-1]:
            if kind == 'migration':
                version, script, checksum, success = fields
                if success != '1' or version in self.history:
                    raise ValueError(f'{path}: failed or duplicate migration V{version}')
                self.history[version] = (script, checksum)
            elif kind == 'table':
                table, collation = fields
                self.tables[table] = collation
            elif kind == 'column':
                table, column, collation, _ = fields
                self.columns[f'{table}.{column}'] = collation
            elif kind == 'unique':
                table, column, index = fields
                self.unique[f'{table}.{column}'].append(index)
            elif kind == 'reference':
                table, column, parent, key = fields
                self.references.append((f'{table}.{column}', f'{parent}.{key}'))
            else:
                raise ValueError(f'{path}: unexpected metadata {kind}')
        if not self.history or not self.tables or not self.columns:
            raise ValueError(f'{path}: empty migration or schema metadata')
        self.version = max(map(int, self.history))

    def summary(self):
        print(f'{self.name} MySQL {self.mysql} V{self.version} database={self.default} server={self.server}')
        for label, values in [('tables', self.tables), ('columns', self.columns)]:
            print(f'{label} ({len(values)}): {dict(Counter(values.values()))}')


def differences(left, right):
    for name in sorted(left.keys() | right.keys()):
        if left.get(name) != right.get(name):
            yield name, left.get(name), right.get(name)


def clean_sql(text):
    return re.sub(r"'(?:''|\\.|[^'])*'|/\*.*?\*/|--[ \t][^\n]*|#[ \t][^\n]*", ' ',
                  text, flags=re.S).replace('`', ' ').lower()


def ddl_errors(text):
    for statement in clean_sql(text).split(';'):
        match = re.search(r'\bcreate\s+table\s+(?:if\s+not\s+exists\s+)?(\w+)', statement)
        if not match:
            continue
        options = statement.rsplit(')', 1)[-1]
        charset = re.search(r'\b(?:character\s+set|charset)\s*=?\s*(\w+)', options)
        rule = re.search(r'\bcollate\s*=?\s*(\w+)', options)
        if not charset or charset[1] != 'utf8mb4' or not rule or rule[1] not in {DEFAULT, EXACT}:
            yield f'{match[1]}: specify table CHARSET=utf8mb4 and COLLATE={DEFAULT} or {EXACT}'


def migration_errors(before, after):
    if not before.history.items() <= after.history.items():
        yield 'upgrade history does not retain the base migrations'
    for version, (script, _) in after.history.items():
        if version not in before.history:
            if not re.fullmatch(r'V[0-9]+__[a-z0-9_]+\.sql', script):
                raise ValueError(f'unexpected migration name {script}')
            sql = (RES / 'db/migration' / script).read_text(encoding='utf-8-sig')
            for error in ddl_errors(sql):
                yield f'{script}: {error}'
    for previous, current, allowed in [(before.tables, after.tables, {DEFAULT, EXACT}),
                                       (before.columns, after.columns, ALLOWED)]:
        for name, old, new in differences(previous, current):
            if new and new not in allowed:
                yield f'{name}: {old} -> {new} uses a nonstandard collation'
    for key, _, rule in differences(before.columns, after.columns):
        if not rule:
            continue
        column = key.split('.', 1)[1]
        owner = OWNERS.get(column)
        if owner in after.columns and rule != after.columns[owner]:
            yield f'{key}: {rule} differs from {owner} ({after.columns[owner]})'
        if (column == 'object_key' or column.endswith('_object_key')) and rule not in {EXACT, 'ascii_bin'}:
            yield f'{key}: use an exact collation for object keys'


# Only unambiguous qualified comparisons. Do not guess aliases in nested/dynamic SQL.
RELATION = re.compile(r'\b(?:from|join|update)\s+(\w+)(?:\s+(?:as\s+)?(\w+))?')
SIDE = r'(binary\s+)?(\w+)\.(\w+)(?:\s+collate\s+(\w+))?'
PAIR = re.compile(r'\b' + SIDE + r'\s*(?:<=>|=|<>|!=)\s*' + SIDE + r'\b')


def comparisons(sql, columns):
    sql = clean_sql(sql)
    aliases = defaultdict(set)
    for table, alias in RELATION.findall(sql):
        aliases[table].add(table)
        if alias:
            aliases[alias].add(table)
    # UPDATE assignments copy values; only predicates compare them.
    sql = re.sub(r'\bset\b.*?(?=\bwhere\b|$)', ' ', sql, flags=re.S)
    pairs = PAIR.findall(sql)
    exact = {frozenset((a, b)) for l, a, x, _, r, b, y, _ in pairs
             if l and r and x == y == 'object_key'}
    for binary1, a, x, rule1, binary2, b, y, rule2 in pairs:
        if len(aliases[a]) != 1 or len(aliases[b]) != 1:
            continue
        left, right = next(iter(aliases[a])) + '.' + x, next(iter(aliases[b])) + '.' + y
        if left not in columns or right not in columns or left == right:
            continue
        keys = {left, right} == {'media_attachment.object_key', 'media_upload_record.object_key'}
        if binary1 and binary2:
            continue
        if keys and not (rule1 or rule2):
            yield f'{left} = {right}: unqualified collation on historical media keys'
        elif keys and frozenset((a, b)) not in exact and (rule1 or rule2) != EXACT:
            yield f'{left} = {right}: missing exact object key comparison'
        elif rule1 and rule2 and rule1 != rule2:
            yield f'{left} = {right}: conflicting explicit collations'
        elif not (rule1 or rule2) and columns[left] != columns[right]:
            yield f'{left} ({columns[left]}) = {right} ({columns[right]})'


def mapper_errors(columns):
    files = sorted((RES / 'mapper').rglob('*.xml')) + sorted((ROOT / 'src/main/java').rglob('*Mapper.java'))
    if not files:
        raise ValueError('no Mapper sources found')
    for path in files:
        text = path.read_text(encoding='utf-8')
        if path.suffix == '.xml':
            text = re.sub(r'<!--.*?-->', '', text, flags=re.S).replace('&lt;', '<').replace('&gt;', '>')
        for part in re.split(r'</(?:select|update|insert|delete|sql)>|@(?:Select|Update|Insert|Delete)\s*\(', text):
            for error in comparisons(part, columns):
                yield f'{path.relative_to(ROOT)}: {error}'


def inventory_report(current, historical):
    historical.summary()
    overlap = current.history.keys() & historical.history.keys()
    print('History differences at shared versions:',
          sorted(int(v) for v in overlap if current.history[v] != historical.history[v]))
    for collection in ('tables', 'columns'):
        changes = list(differences(getattr(current, collection), getattr(historical, collection)))
        print(f'{len(changes)} {collection} with different collations or missing objects')
        for name, fresh, actual in changes:
            print('REVIEW', name, 'fresh=', fresh, 'observed=', actual,
                  'unique=', ','.join(historical.unique.get(name, [])) or '-')
    groups = defaultdict(lambda: defaultdict(list))
    for key, collation in historical.columns.items():
        table, column = key.split('.', 1)
        groups[column][collation].append(table)
        owner = OWNERS.get(column)
        if owner in historical.columns and historical.columns[owner] != collation:
            print('OWNER_REVIEW', key, collation, owner, historical.columns[owner])
        if collation not in ALLOWED and current.columns.get(key) == collation:
            print('LEGACY', key, collation)
    for name, rules in sorted(groups.items()):
        if len(rules) > 1:
            print('SAME_NAME', name, dict(rules))
    for error in mapper_errors(historical.columns):
        print('REVIEW', error)
    for path in sorted((RES / 'db/validation').glob('*.sql')):
        for sql in clean_sql(path.read_text(encoding='utf-8-sig')).split(';'):
            for error in comparisons(sql, historical.columns):
                print('REVIEW', path.name, error)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('snapshot', type=Path)
    parser.add_argument('--schema', required=True)
    parser.add_argument('--before', type=Path, help='base before CI upgrade')
    parser.add_argument('--upgrade', type=Path, help='CI upgrade result, must match snapshot')
    parser.add_argument('--inventory', type=Path, help='historical schema to compare, report only')
    args = parser.parse_args()
    current = Inventory(args.snapshot)
    if current.name != args.schema or bool(args.before) != bool(args.upgrade):
        raise ValueError('check schema identity and supply both --before and --upgrade')
    current.summary()
    if {script for script, _ in current.history.values()} != {p.name for p in (RES / 'db/migration').glob('V*__*.sql')}:
        raise ValueError('fresh inventory does not match checkout migration files')
    errors = list(mapper_errors(current.columns))
    if current.default != DEFAULT or current.server != DEFAULT:
        errors.append('unexpected CI database/server collation')
    for child, parent in current.references:
        if current.columns[child] != current.columns[parent]:
            errors.append(f'foreign key: {child} -> {parent}')
    if args.before:
        before, upgrade = Inventory(args.before), Inventory(args.upgrade)
        if before.name != upgrade.name or current.name == upgrade.name:
            raise ValueError('expected separate fresh and upgrade databases')
        errors.extend(migration_errors(before, upgrade))
        if current.history != upgrade.history or current.default != upgrade.default:
            errors.append('fresh and upgraded migration histories or database defaults differ')
        for collection in ('tables', 'columns'):
            for name, fresh, actual in differences(getattr(current, collection), getattr(upgrade, collection)):
                errors.append(f'{name}: fresh={fresh} upgrade={actual}')
    if args.inventory:
        inventory_report(current, Inventory(args.inventory))
    for error in errors:
        print('FAIL', error, file=sys.stderr)
    return int(bool(errors))


if __name__ == '__main__':
    sys.exit(main())
