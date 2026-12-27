"""The merged repo has two distinct loader-specific audits."""
import ast
from pathlib import Path
import sys

root=Path(__file__).resolve().parent
for name in ("fast-login.py","city-player.py"):
    script=root/name
    tree=ast.parse(script.read_text())
    path_change=next(n for n in tree.body if isinstance(n,ast.Expr)
                     and ast.unparse(n.value).startswith("sys.path."))
    audit_import=next(n for n in tree.body if isinstance(n,ast.ImportFrom)
                     and n.module=="cold_city_player")
    ns={"__file__":str(script),"sys":sys,"pathlib":__import__("pathlib")}
    exec(compile(ast.Module(body=[path_change,audit_import],type_ignores=[]),str(script),"exec"),ns)
    assert Path(sys.modules[ns["verify"].__module__].__file__).resolve()==root/"cold_city_player.py"
print("WWL Youer adapter-local cold audit import PASS")
