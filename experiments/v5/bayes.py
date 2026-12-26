"""Exact v5 sensor-family reference via rational binomial and hypergeometric sums."""
from fractions import Fraction as F
from math import comb
import json
from pathlib import Path

HIGH = F(4, 5)
LOW = F(3, 5)


def probability(positive, total, p):
    return comb(total, positive) * p ** positive * (1 - p) ** (total - positive)


def sign_accuracy(decision):
    """By response symmetry, condition on truth=1; a tie uses a fair coin."""
    return F(1) if decision > 0 else F(0) if decision < 0 else F(1, 2)


def posterior_sign(high_delta, low_delta):
    # Compare exact posterior odds to 1 without floating-point log rounding.
    return F(4) ** high_delta * F(3, 2) ** low_delta - 1


def independent_accuracy(h, l, rule='weighted'):
    mass = score = F(0)
    for high_positive in range(h + 1):
        for low_positive in range(l + 1):
            weight = probability(high_positive, h, HIGH) * probability(low_positive, l, LOW)
            high_delta = 2 * high_positive - h
            low_delta = 2 * low_positive - l
            decision = posterior_sign(high_delta, low_delta) if rule == 'weighted' else high_delta + low_delta
            mass += weight
            score += weight * sign_accuracy(decision)
    assert mass == 1, (h, l, mass)
    assert F(1, 2) <= score <= 1
    return score


def uniform_accuracy(h, l, budget):
    total = h + l
    mass = score = F(0)
    for high_count in range(max(0, budget - l), min(h, budget) + 1):
        low_count = budget - high_count
        weight = F(comb(h, high_count) * comb(l, low_count), comb(total, budget))
        mass += weight
        score += weight * independent_accuracy(high_count, low_count)
    assert mass == 1
    return score


def stress_accuracy(h, l, rule):
    """All h high slots contain one common Bernoulli report copied h times."""
    mass = score = F(0)
    for shared in (0, 1):
        for low_positive in range(l + 1):
            weight = (HIGH if shared else 1 - HIGH) * probability(low_positive, l, LOW)
            delta = 2 * shared - 1
            low_delta = 2 * low_positive - l
            if rule == 'naive_independence':
                decision = posterior_sign(h * delta, low_delta)
            elif rule == 'corrected':
                decision = posterior_sign(delta, low_delta)
            elif rule == 'majority':
                decision = h * delta + low_delta
            else:
                raise ValueError(rule)
            mass += weight
            score += weight * sign_accuracy(decision)
    assert mass == 1
    return score


def record(value):
    return {'numerator': value.numerator, 'denominator': value.denominator, 'accuracy': float(value)}


def threshold(curve, target):
    budget = next((k for k, accuracy in enumerate(curve) if accuracy >= target), None)
    return {'target': float(target), 'budget': budget,
            'expected_accuracy': record(curve[budget]) if budget is not None else None}


def area(curve):
    # Protocol's normalized trapezoidal area over budgets [0,n].
    return (sum(curve[1:-1], F(0)) + (curve[0] + curve[-1]) / 2) / (len(curve) - 1)


def study(n):
    h, l = n // 3, 2 * n // 3
    reliable = [independent_accuracy(min(k, h), max(0, k-h)) for k in range(n+1)]
    random = [uniform_accuracy(h, l, k) for k in range(n+1)]
    majority = independent_accuracy(h, l, 'majority')
    assert reliable[0] == random[0] == F(1, 2)
    assert reliable[-1] == random[-1] == independent_accuracy(h, l)
    assert reliable[-1] >= majority
    assert all(x <= y for x, y in zip(reliable, reliable[1:]))
    assert all(x <= y for x, y in zip(random, random[1:]))
    assert all(x >= y for x, y in zip(reliable, random))
    stress = {rule: stress_accuracy(h, l, rule) for rule in ('naive_independence', 'corrected', 'majority')}
    assert stress['corrected'] >= max(stress['naive_independence'], stress['majority'])
    return {'n': n, 'high_reports': h, 'low_reports': l,
            'full_weighted': record(reliable[-1]), 'full_majority': record(majority),
            'weighting_gain': record(reliable[-1] - majority),
            'budget_curves': [{'budget': k, 'reliable_first': record(a), 'uniform_random': record(b),
                               'gain': record(a-b)} for k, (a, b) in enumerate(zip(reliable, random))],
            'normalized_area': {'reliable_first': record(area(reliable)), 'uniform_random': record(area(random)),
                                'gain': record(area(reliable)-area(random))},
            'minimum_fixed_budget_for_expected_accuracy': {'reliable_first': [threshold(reliable, t) for t in (F(4,5), F(9,10))],
                                                          'uniform_random': [threshold(random, t) for t in (F(4,5), F(9,10))]},
            'copied_high_stress': {rule: record(score) for rule, score in stress.items()}}


if __name__ == '__main__':
    result = {'description': 'Exact accuracy under the v5 fixed prior and sensor law; condition on truth=1 by symmetry. '
                           'A fair independent coin resolves exact odds/vote ties. Budget thresholds are fixed counts '
                           'whose population expected accuracy first crosses the target, not expected adaptive stopping times.',
              'high_correctness': str(HIGH), 'low_correctness': str(LOW), 'prior': '1/2',
              'arithmetic': 'Fraction rational arithmetic, binomial convolution, hypergeometric mixing',
              'validation': 'Probability mass=1 for every convolution and mixture; full-budget agreement; '
                            'budget monotonicity and reliable-first dominance; corrected stress Bayes dominance.',
              'sizes': [study(n) for n in (9, 27)]}
    Path(__file__).with_suffix('.json').write_text(json.dumps(result, indent=2), encoding='utf-8')
    for study_result in result['sizes']:
        print(json.dumps({key: value for key, value in study_result.items() if key != 'budget_curves'}, indent=2))
