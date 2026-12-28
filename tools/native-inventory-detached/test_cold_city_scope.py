"""Offline synthetic proof for explicit native-only zero-protection scope."""
import base64
import hashlib
import json
import struct
import unittest
from cold_city_player import protected_mask

COORD=(3,-2)
SEED=123
SOURCE='a'*64
PREPARED='b'*64
SCOPE='c'*64


def plan(chunks=None):
    return json.dumps({'stage':'coarse-reserved','world_seed':SEED,
                       'chunks':{} if chunks is None else chunks},sort_keys=True).encode()


def journal(plan_raw,source=SOURCE,prepared=PREPARED,scope=SCOPE,coord=COORD,state='COMMITTED'):
    body=struct.pack('>iiii',0x57574c4a,1,*coord)
    for item in (hashlib.sha256(plan_raw).hexdigest(),source,prepared,scope,state):
        raw=item.encode('ascii');body+=struct.pack('>H',len(raw))+raw
    body+=bytes(16)
    return body+hashlib.sha256(body).digest()


class ColdScope(unittest.TestCase):
    def setUp(self):
        self.plan=plan();self.journal=journal(self.plan)
        self.pin={'mask':'','native_only_apron':True,'source_pin':SOURCE,
                  'prepared_semantic_digest':PREPARED,'digest':SCOPE}
        self.commit={'scope':SCOPE,'protected':SCOPE,'actual':PREPARED,
                     'marks':0,'changes':0,'ticks':0,'gravity':0,'falling':0}

    def verify(self, *args, **kwargs):
        return protected_mask(self.pin,self.commit,COORD,SEED,self.plan,self.journal)

    def test_explicit_unchanged_native_only(self):
        self.assertEqual(self.verify(),b'')

    def test_empty_without_explicit_assertion_refused(self):
        for flag in (False,None,'true'):
            self.pin['native_only_apron']=flag
            with self.assertRaises(AssertionError):self.verify()

    def test_empty_with_fixed_plan_chunk_refused(self):
        self.plan=plan({'3,-2':{'grade_columns':[[0,0,0,0,70]]}})
        self.journal=journal(self.plan)
        with self.assertRaises(AssertionError):self.verify()

    def test_all_journal_identity_fields_required(self):
        for opts in ({'source':'d'*64},{'prepared':'d'*64},{'scope':'d'*64},
                     {'coord':(2,-2)},{'state':'PREPARED'}):
            self.journal=journal(self.plan,**opts)
            with self.assertRaises(AssertionError):self.verify()
        self.journal=journal(self.plan)[:-1]+b'\x00'
        with self.assertRaises(AssertionError):self.verify()
        self.journal=journal(plan({'0,0':{}}))
        with self.assertRaises(AssertionError):self.verify()

    def test_missing_or_wrong_plan_or_ledger_refused(self):
        self.journal=None
        with self.assertRaises(AssertionError):self.verify()
        self.journal=journal(self.plan);self.plan=None
        with self.assertRaises(AssertionError):self.verify()

    def test_native_effects_permitted_only_existing_runtime_proof(self):
        self.commit['actual']='d'*64
        with self.assertRaises(AssertionError):self.verify()
        self.commit['ticks']=1
        self.assertEqual(self.verify(),b'')

    def test_nonzero_authored_not_native_only(self):
        self.pin['mask']='AQ=='
        with self.assertRaises(AssertionError):self.verify()
        del self.pin['native_only_apron']
        self.assertEqual(self.verify(),b'\x01')

    def test_invalid_zero_padding_and_oversize_refused(self):
        self.pin['mask']='AA=='
        with self.assertRaises(AssertionError):self.verify()
        self.pin['mask']=base64.b64encode(bytes(12288)+b'\x01').decode()
        self.pin['native_only_apron']=False
        with self.assertRaises(AssertionError):self.verify()


if __name__=='__main__':unittest.main()
