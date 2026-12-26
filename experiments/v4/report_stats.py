"""Recompute the frozen block analysis and keep both margin conventions visible."""
from natural import HERE, read, save
from analyze import analyze
from verify import check

folder=HERE/"natural"
result=analyze(read(folder/"blocks.json"))
h2=result["H2"]["four_query_vs_full_greedy"]
h2["original_two_sided_interval_lower"]=h2["paired_block_bootstrap_95ci"][0]
h2["passes_using_two_sided_interval"]=h2["original_two_sided_interval_lower"]>h2["margin"]
save(folder/"summary.json",result)
save(HERE/"verification.json",check())
